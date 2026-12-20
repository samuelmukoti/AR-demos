package com.example.showcase.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.showcase.ShowcaseViewModel
import com.example.showcase.catalog.Product
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.PlaneFinderConfig
import com.google.ar.core.Session
import com.google.ar.core.Pose

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShowcaseScreen(viewModel: ShowcaseViewModel) {
    val products by viewModel.products.collectAsState()
    val selected by viewModel.selected.collectAsState()
    val isPlaced by viewModel.isPlaced.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(selected?.name ?: "AR Product Showcase") },
                navigationIcon = {
                    if (selected != null) {
                        IconButton(onClick = { viewModel.backToList() }) {
                            Text("←", fontSize = 20.sp)
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (selected == null) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Text(
                        "Tap a product to view it in your space",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                items(products) { product ->
                    ProductCard(product = product, onClick = { viewModel.selectProduct(product) })
                }
            }
        } else {
            ProductDetail(
                product = selected!!,
                isPlaced = isPlaced,
                onPlace = { pose -> viewModel.placeProduct(pose) },
                onClear = { viewModel.clearPlacement() },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            )
        }
    }
}

@Composable
private fun ProductCard(product: Product, onClick: () -> Unit) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .background(Color(product.colorHex), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(product.name.take(1), fontWeight = FontWeight.Bold, color = Color.Black)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(product.name, style = MaterialTheme.typography.titleMedium)
                Text(
                    product.tagline,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                "$${product.priceUsd.toInt()}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun ProductDetail(
    product: Product,
    isPlaced: Boolean,
    onPlace: (Pose) -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier
) {
    var arError by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = modifier.padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // AR viewport (product stage)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color.Black, RoundedCornerShape(20.dp))
        ) {
            ArStage(
                modifier = Modifier.fillMaxSize(),
                productColor = Color(product.colorHex),
                isPlaced = isPlaced,
                onPlace = onPlace,
                onError = { arError = it }
            )

            if (arError != null) {
                Text(
                    "AR Error: $arError",
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(8.dp)
                )
            }

            if (!isPlaced && arError == null) {
                Text(
                    "Point at a surface and tap Place",
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(16.dp)
                        .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        // Product info
        Text(product.name, style = MaterialTheme.typography.headlineSmall)
        Text(
            product.description,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            product.specs.forEach { spec ->
                AssistChip(onClick = {}, label = { Text(spec) })
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "$${product.priceUsd.toInt()}",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            if (isPlaced) {
                OutlinedButton(onClick = onClear) { Text("Reposition") }
            } else {
                Button(
                    onClick = {
                        // MVP: place at a default pose in front of the camera.
                        // Real hit-test pose comes from PlacementController.
                        onPlace(Pose())
                    }
                ) { Text("Place in your space") }
            }
        }
    }
}

@Composable
private fun ArStage(
    modifier: Modifier = Modifier,
    productColor: Color,
    isPlaced: Boolean,
    onPlace: (Pose) -> Unit,
    onError: (String) -> Unit
) {
    AndroidView(
        modifier = modifier,
        factory = { context ->
            try {
                ArCoreApk.getInstance().requestInstall(context, true)
                Session(context, Config().apply {
                    planeFinderConfig = PlaneFinderConfig.Builder()
                        .setHorizontalPlaneFindingMode(PlaneFinderConfig.Mode.HORIZONTAL)
                        .build()
                }).also { it.resume() }
                android.view.View(context)
            } catch (e: Exception) {
                onError(e.message ?: "AR unavailable")
                android.view.View(context)
            }
        }
    )

    // MVP product stage: colored pedestal representing the placed product.
    if (isPlaced) {
        Box(
            modifier = modifier,
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .background(productColor, RoundedCornerShape(16.dp))
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .width(120.dp)
                        .height(12.dp)
                        .background(Color.Gray.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
                )
            }
        }
    }
}