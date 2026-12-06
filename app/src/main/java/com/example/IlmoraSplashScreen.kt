package com.example

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.IlmoraOrange
import com.example.ui.theme.IlmoraRoyalBlue
import com.example.ui.theme.IlmoraRoyalBlueDark
import com.example.ui.theme.IlmoraWhite

@Composable
fun IlmoraSplashOverlay(visible: Boolean, versionName: String) {
  AnimatedVisibility(
    visible = visible,
    enter = fadeIn(),
    exit = fadeOut(),
  ) {
    Box(
      modifier =
        Modifier.fillMaxSize()
          .background(
            Brush.verticalGradient(colors = listOf(IlmoraRoyalBlue, IlmoraRoyalBlueDark))
          )
          .padding(24.dp)
          .testTag("ilmora_splash_screen"),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        Surface(
          modifier = Modifier.size(104.dp),
          shape = RoundedCornerShape(28.dp),
          color = IlmoraWhite,
          shadowElevation = 12.dp,
        ) {
          Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            IlmoraBagLogoMark(modifier = Modifier.size(72.dp))
          }
        }

        Spacer(modifier = Modifier.height(22.dp))

        Text(
          text = stringResource(R.string.app_name),
          color = IlmoraWhite,
          fontSize = 30.sp,
          fontWeight = FontWeight.Black,
          letterSpacing = 2.sp,
        )

        Spacer(modifier = Modifier.height(4.dp))

        Text(
          text = stringResource(R.string.splash_subtitle),
          color = Color(0xFFE2E8F0),
          fontSize = 13.sp,
          fontWeight = FontWeight.Bold,
          textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(14.dp))

        Surface(
          shape = RoundedCornerShape(50),
          color = IlmoraOrange,
        ) {
          Text(
            text = stringResource(R.string.splash_badge),
            color = Color(0xFF0F172A),
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
          )
        }

        Spacer(modifier = Modifier.height(32.dp))

        CircularProgressIndicator(
          color = IlmoraOrange,
          trackColor = Color.White.copy(alpha = 0.25f),
          strokeWidth = 3.dp,
          modifier = Modifier.size(28.dp),
        )
      }

      Column(
        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        Text(
          text = stringResource(R.string.company_name),
          color = Color.White.copy(alpha = 0.85f),
          fontSize = 12.sp,
          fontWeight = FontWeight.Bold,
          letterSpacing = 1.sp,
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = "v$versionName",
          color = Color.White.copy(alpha = 0.65f),
          fontSize = 11.sp,
        )
      }
    }
  }
}

@Composable
fun IlmoraBagLogoMark(modifier: Modifier = Modifier) {
  Canvas(modifier = modifier) {
    val scaleX = size.width / 36f
    val scaleY = size.height / 36f
    fun x(v: Float) = v * scaleX
    fun y(v: Float) = v * scaleY

    // Royal Blue badge background
    drawRoundRect(
      color = IlmoraRoyalBlue,
      cornerRadius = androidx.compose.ui.geometry.CornerRadius(x(9f), y(9f)),
      size = size,
    )

    // White shopping bag body
    val bagPath =
      Path().apply {
        moveTo(x(8f), y(14f))
        lineTo(x(28f), y(14f))
        lineTo(x(26f), y(27f))
        cubicTo(x(25.8f), y(28.2f), x(24.8f), y(29f), x(23.6f), y(29f))
        lineTo(x(12.4f), y(29f))
        cubicTo(x(11.2f), y(29f), x(10.2f), y(28.2f), x(10f), y(27f))
        close()
      }
    drawPath(bagPath, color = IlmoraWhite)

    // Orange handle
    val handlePath =
      Path().apply {
        moveTo(x(13f), y(14f))
        lineTo(x(13f), y(11.8f))
        cubicTo(x(13f), y(9.1f), x(15.2f), y(7f), x(18f), y(7f))
        cubicTo(x(20.8f), y(7f), x(23f), y(9.1f), x(23f), y(11.8f))
        lineTo(x(23f), y(14f))
      }
    drawPath(
      handlePath,
      color = IlmoraOrange,
      style = Stroke(width = x(2.4f), cap = StrokeCap.Round),
    )

    // Bold Royal Blue M mark
    val mPath =
      Path().apply {
        moveTo(x(12.2f), y(20f))
        lineTo(x(15.2f), y(17.2f))
        lineTo(x(17.4f), y(21f))
        lineTo(x(20.4f), y(17.2f))
      }
    drawPath(
      mPath,
      color = IlmoraRoyalBlue,
      style = Stroke(width = x(2.5f), cap = StrokeCap.Round, join = StrokeJoin.Round),
    )

    // Orange speed/delivery lines
    drawLine(
      color = IlmoraOrange,
      start = Offset(x(21.2f), y(23f)),
      end = Offset(x(25.4f), y(23f)),
      strokeWidth = x(1.8f),
      cap = StrokeCap.Round,
    )
    drawLine(
      color = IlmoraOrange,
      start = Offset(x(22.6f), y(25.5f)),
      end = Offset(x(27f), y(25.5f)),
      strokeWidth = x(1.8f),
      cap = StrokeCap.Round,
    )
  }
}
