"use strict";

const test = require("node:test");
const assert = require("node:assert/strict");
const { EventEmitter } = require("node:events");
const {
  handleRequest,
  validateGitHubSegment,
  normalizeRepoPath,
  isProtectedRepoPath,
  verifyApkBufferBasics,
  sha256Hex,
} = require("../server");

function invokeHandler(method, url, bodyObj = null, headers = {}) {
  return new Promise((resolve) => {
    const req = new EventEmitter();
    req.method = method;
    req.url = url;
    req.headers = Object.assign({ host: "localhost" }, headers);
    let status = 200;
    let raw = "";
    const res = {
      setHeader() {},
      writeHead(code) { status = code; },
      end(chunk) {
        if (chunk) raw += String(chunk);
        resolve({ status, json: raw ? JSON.parse(raw) : null });
      },
    };
    handleRequest(req, res);
    process.nextTick(() => {
      if (bodyObj != null) {
        req.emit("data", Buffer.from(JSON.stringify(bodyObj), "utf8"));
      }
      req.emit("end");
    });
  });
}

test("validates repository segments and blocks traversal", () => {
  assert.equal(validateGitHubSegment("howiearn53-cyber"), "howiearn53-cyber");
  assert.equal(validateGitHubSegment("ilmora-technologies"), "ilmora-technologies");
  assert.throws(() => validateGitHubSegment("../other"));
  assert.equal(normalizeRepoPath("docs/changelog.md"), "docs/changelog.md");
  assert.throws(() => normalizeRepoPath("../../etc/passwd"));
});

test("blocks critical keystore and signing paths from remote write", () => {
  assert.equal(isProtectedRepoPath("debug.keystore"), true);
  assert.equal(isProtectedRepoPath("app/my-upload-key.jks"), true);
  assert.equal(isProtectedRepoPath(".env"), true);
  assert.equal(isProtectedRepoPath(".git/config"), true);
  assert.equal(isProtectedRepoPath("docs/release-notes.md"), false);
});

test("verifies APK ZIP header and SHA-256 digest strictly", () => {
  const buf = Buffer.alloc(120 * 1024, 0x41);
  buf[0] = 0x50;
  buf[1] = 0x4b;
  buf[2] = 0x03;
  buf[3] = 0x04;
  const digest = sha256Hex(buf);
  assert.equal(verifyApkBufferBasics(buf, digest, 4), digest);
  assert.throws(() => verifyApkBufferBasics(buf, "0".repeat(64), 4), /SHA-256 mismatch/);
  assert.throws(() => verifyApkBufferBasics(Buffer.from("not-apk"), digest, 4));
});

test("serves /health v1.4.0 and rejects unauthorized /api/github calls without secret", async () => {
  const health = await invokeHandler("GET", "/health");
  assert.equal(health.status, 200);
  assert.equal(health.json.ok, true);
  assert.equal(health.json.version, "1.4.0");
  assert.equal(health.json.repository, "howiearn53-cyber/ilmora-technologies");

  const unauth = await invokeHandler("GET", "/api/github/status");
  assert.equal(unauth.json.ok, false);
  assert.ok([401, 503].includes(unauth.status));
});

test("records telemetry pings cleanly", async () => {
  const res = await invokeHandler("POST", "/api/updates/telemetry", {
    versionCode: 5,
    versionName: "1.4.0",
  });
  assert.equal(res.status, 200);
  assert.equal(res.json.ok, true);
});

test("syncs customer shopping lists across devices and enforces account authHash match", async () => {
  const fs = require("node:fs");
  const path = require("node:path");
  const listsFile = path.join(__dirname, "..", "data", "shopping_lists.json");
  const prevRaw = fs.existsSync(listsFile) ? fs.readFileSync(listsFile, "utf8") : null;
  try {
    const custId = "ILM-99901";
    const validHash = "salt:abcdef0123456789abcdef0123456789";
    const firstSync = await invokeHandler("POST", "/api/customer/shopping-lists/sync", {
      customerId: custId,
      phone: "03001234567",
      authHash: validHash,
      lists: [
        {
          id: "LST-TEST-1",
          name: "Weekly Kitchen",
          updatedAt: "2026-12-06T08:00:00Z",
          items: [
            { id: "LITEM-1", productId: "P-1", customName: "", qty: 2, checked: false, status: "pending" },
          ],
        },
      ],
      deletedListIds: [],
    });
    assert.equal(firstSync.status, 200);
    assert.equal(firstSync.json.ok, true);
    assert.equal(firstSync.json.lists.length, 1);
    assert.equal(firstSync.json.lists[0].items[0].status, "pending");

    const wrongHashSync = await invokeHandler("POST", "/api/customer/shopping-lists/sync", {
      customerId: custId,
      phone: "03001234567",
      authHash: "wrong:000000000000000000000000000000",
      lists: [],
      deletedListIds: [],
    });
    assert.equal(wrongHashSync.status, 403);
    assert.equal(wrongHashSync.json.ok, false);
  } finally {
    if (prevRaw !== null) {
      fs.writeFileSync(listsFile, prevRaw, "utf8");
    }
  }
});

