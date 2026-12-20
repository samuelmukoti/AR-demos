package com.example.showcase

import androidx.lifecycle.ViewModel
import com.example.showcase.catalog.Catalog
import com.example.showcase.catalog.Product
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ShowcaseViewModel : ViewModel() {

    private val _products = MutableStateFlow(Catalog.products)
    val products: StateFlow<List<Product>> = _products.asStateFlow()

    private val _selected = MutableStateFlow<Product?>(null)
    val selected: StateFlow<Product?> = _selected.asStateFlow()

    private val _isPlaced = MutableStateFlow(false)
    val isPlaced: StateFlow<Boolean> = _isPlaced.asStateFlow()

    private val _placedPose = MutableStateFlow<com.google.ar.core.Pose?>(null)
    val placedPose: StateFlow<com.google.ar.core.Pose?> = _placedPose.asStateFlow()

    fun selectProduct(product: Product) {
        _selected.value = product
        _isPlaced.value = false
    }

    fun placeProduct(pose: com.google.ar.core.Pose) {
        if (_selected.value == null) return
        _placedPose.value = pose
        _isPlaced.value = true
    }

    fun clearPlacement() {
        _isPlaced.value = false
        _placedPose.value = null
    }

    fun backToList() {
        _selected.value = null
        clearPlacement()
    }
}