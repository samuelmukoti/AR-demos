package com.ardemos.showcase

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ardemos.core.logic.*
import com.ardemos.spotlight.logic.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SpotlightUiState(
    val products: List<Product> = ProductCatalog.allProducts(),
    val selectedProduct: Product = ProductCatalog.allProducts().first(),
    val selectedVariantId: String = "midnight",
    val selectedOptions: Set<String> = emptySet(),
    val explodeT: Float = 0f,
    val sizeMode: SizeMode = SizeMode.TRUE_SIZE,
    val selectedHotspotId: String? = null,
    val currentYaw: Float = 0f,
    val compareMode: Boolean = false,
    val compareProduct: Product? = null,
    val bag: Bag = Bag(emptyList()),
    val screen: Screen = Screen.CAROUSEL,
) {
    val configuredProduct: Product
        get() = selectedProduct
    
    val currentPrice: Int
        get() = Pricing.calculateUnitPrice(configuredProduct, selectedVariantId, selectedOptions)
    
    val formattedPrice: String
        get() = Pricing.formatPrice(currentPrice)
    
    val fromPrice: Int
        get() = configuredProduct.basePrice
    
    val fromPriceFormatted: String
        get() = Pricing.formatPrice(fromPrice)
    
    enum class Screen {
        CAROUSEL,
        VIEWER,
        COMPARE,
        BAG
    }
}

class SpotlightViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(SpotlightUiState())
    val uiState: StateFlow<SpotlightUiState> = _uiState.asStateFlow()
    
    private val products = ProductCatalog.allProducts()
    private var turntable = Turntable(SystemTimeSource(), idleTimeoutMs = 2000L, autoRotateSpeed = 20f, friction = 0.92f)
    
    // M21: Keep yaw in separate state flow, not in the main UI state to avoid recomposing everything
    private val _currentYaw = MutableStateFlow(0f)
    val currentYaw: StateFlow<Float> = _currentYaw.asStateFlow()
    
    init {
        startAutoRotate()
    }
    
    private fun startAutoRotate() {
        viewModelScope.launch {
            while (true) {
                turntable.update(0.016f)  // 60 FPS
                _currentYaw.value = turntable.getYaw()
                delay(16)
            }
        }
    }
    
    fun selectProduct(product: Product) {
        val state = _uiState.value
        _uiState.value = state.copy(
            selectedProduct = product,
            selectedVariantId = product.variants.first().id,
            selectedOptions = emptySet(),
            selectedHotspotId = null,
            explodeT = 0f
        )
    }
    
    fun selectVariant(variantId: String) {
        val state = _uiState.value
        val variantExists = state.selectedProduct.variants.any { it.id == variantId }
        if (variantExists) {
            _uiState.value = state.copy(selectedVariantId = variantId)
        }
    }
    
    fun toggleOption(optionId: String) {
        val state = _uiState.value
        val optionExists = state.selectedProduct.options.any { it.id == optionId }
        if (optionExists) {
            val newOptions = if (optionId in state.selectedOptions) {
                state.selectedOptions - optionId
            } else {
                state.selectedOptions + optionId
            }
            _uiState.value = state.copy(selectedOptions = newOptions)
        }
    }
    
    fun setExplode(t: Float) {
        _uiState.value = _uiState.value.copy(explodeT = t.coerceIn(0f, 1f))
    }
    
    fun setSizeMode(mode: SizeMode) {
        _uiState.value = _uiState.value.copy(sizeMode = mode)
    }
    
    fun selectHotspot(hotspotId: String?) {
        val state = _uiState.value
        if (hotspotId == null) {
            _uiState.value = state.copy(selectedHotspotId = null)
        } else {
            val hotspotExists = state.selectedProduct.hotspots.any { it.id == hotspotId }
            if (hotspotExists) {
                _uiState.value = state.copy(selectedHotspotId = hotspotId)
            }
        }
    }
    
    fun drag(deltaYaw: Float) {
        turntable.drag(deltaYaw)
    }
    
    // M14: Turn the product to face a specific yaw
    fun turnTo(targetYaw: Float) {
        turntable.turnTo(targetYaw)
    }
    
    fun addToBag() {
        val state = _uiState.value
        val configured = ConfiguredItem(
            productId = state.selectedProduct.id,
            variantId = state.selectedVariantId,
            selectedOptions = state.selectedOptions,
            quantity = 1
        )
        val newBag = Pricing.addToBag(state.bag, configured)
        _uiState.value = state.copy(bag = newBag)
    }
    
    fun changeQuantity(productId: String, variantId: String, selectedOptions: Set<String>, newQuantity: Int) {
        val state = _uiState.value
        val newBag = Pricing.changeQuantity(state.bag, productId, variantId, selectedOptions, newQuantity)
        _uiState.value = state.copy(bag = newBag)
    }
    
    fun enableCompareMode(product: Product) {
        _uiState.value = _uiState.value.copy(
            compareMode = true,
            compareProduct = product,
            screen = SpotlightUiState.Screen.COMPARE
        )
    }
    
    fun disableCompareMode() {
        _uiState.value = _uiState.value.copy(
            compareMode = false,
            compareProduct = null,
            screen = SpotlightUiState.Screen.VIEWER
        )
    }
    
    fun navigateToScreen(screen: SpotlightUiState.Screen) {
        _uiState.value = _uiState.value.copy(screen = screen)
    }
}