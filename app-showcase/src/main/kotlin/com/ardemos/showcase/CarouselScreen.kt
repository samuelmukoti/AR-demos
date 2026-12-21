package com.ardemos.showcase

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ardemos.core.xr.*
import com.ardemos.spotlight.logic.*

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CarouselScreen(
    viewModel: SpotlightViewModel,
    onProductSelected: (Product) -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val products = uiState.products
    val pagerState = rememberPagerState(pageCount = { products.size })
    val accent = Color(0xFFFF6FB5)
    val accent2 = Color(0xFFB18CFF)
    
    Backdrop {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "Spotlight",
                        style = MaterialTheme.typography.displaySmall,
                        color = Suite.palette.onGlass
                    )
                    Text(
                        "AR Product Showcase",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Suite.palette.onGlassMuted
                    )
                }
                GlassIconButton(
                    Icons.Rounded.ShoppingBag,
                    "Bag (${uiState.bag.itemCount})",
                    onClick = { viewModel.navigateToScreen(SpotlightUiState.Screen.BAG) }
                )
            }
            
            Spacer(Modifier.height(24.dp))
            
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f),
                pageSpacing = 16.dp
            ) { page ->
                val product = products[page]
                ProductCarouselCard(
                    product = product,
                    accent = accent,
                    accent2 = accent2,
                    onClick = {
                        viewModel.selectProduct(product)
                        onProductSelected(product)
                    }
                )
            }
            
            Spacer(Modifier.height(16.dp))
            
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                repeat(products.size) { iteration ->
                    val color = if (pagerState.currentPage == iteration) accent else Color.Gray.copy(alpha = 0.3f)
                    Box(
                        modifier = Modifier
                            .padding(4.dp)
                            .clip(CircleShape)
                            .background(color)
                            .size(if (pagerState.currentPage == iteration) 12.dp else 8.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun ProductCarouselCard(
    product: Product,
    accent: Color,
    accent2: Color,
    onClick: () -> Unit
) {
    var animatedRotation by remember { mutableStateOf(0f) }
    val infiniteTransition = rememberInfiniteTransition(label = "rotation")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(30000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )
    
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        corner = 28.dp,
        padding = 0.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .background(
                    Brush.linearGradient(
                        colors = listOf(accent.copy(alpha = 0.3f), accent2.copy(alpha = 0.2f)),
                        start = Offset(0f, 0f),
                        end = Offset.Infinite
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(180.dp)) {
                val centerX = size.width / 2
                val centerY = size.height / 2
                val radius = size.minDimension * 0.4f
                
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accent.copy(alpha = 0.6f), accent2.copy(alpha = 0.3f), Color.Transparent),
                        center = Offset(centerX, centerY),
                        radius = radius
                    )
                )
                
                val path = Path()
                val points = product.model.parts.mapIndexed { index, part ->
                    val angle = (index.toFloat() / product.model.parts.size) * 2f * Math.PI.toFloat() + Math.toRadians(rotation.toDouble()).toFloat()
                    val x = centerX + radius * 0.6f * Math.cos(angle.toDouble()).toFloat()
                    val y = centerY + radius * 0.6f * Math.sin(angle.toDouble()).toFloat()
                    Offset(x, y)
                }
                
                if (points.isNotEmpty()) {
                    path.moveTo(points[0].x, points[0].y)
                    for (i in 1 until points.size) {
                        path.lineTo(points[i].x, points[i].y)
                    }
                    path.close()
                    
                    drawPath(
                        path = path,
                        brush = Brush.linearGradient(
                            colors = listOf(accent, accent2),
                            start = Offset(0f, 0f),
                            end = Offset(size.width, size.height)
                        ),
                        style = Stroke(width = 3.dp.toPx())
                    )
                }
            }
        }
        
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp)
        ) {
            Text(
                product.name,
                style = MaterialTheme.typography.headlineSmall,
                color = Suite.palette.onGlass
            )
            Spacer(Modifier.height(4.dp))
            Text(
                product.tagline,
                style = MaterialTheme.typography.bodyMedium,
                color = Suite.palette.onGlassMuted
            )
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "From",
                        style = MaterialTheme.typography.labelSmall,
                        color = Suite.palette.onGlassMuted
                    )
                    Text(
                        Pricing.formatPrice(product.basePrice),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = accent
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "View in AR",
                        style = MaterialTheme.typography.labelLarge,
                        color = Suite.palette.accent
                    )
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        Icons.AutoMirrored.Rounded.ArrowForward,
                        null,
                        tint = Suite.palette.accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}