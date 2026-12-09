package pe.ofertas.cazador.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardDoubleArrowDown
import androidx.compose.material.icons.filled.KeyboardDoubleArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.TravelExplore
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import pe.ofertas.cazador.model.Deal
import pe.ofertas.cazador.model.DealsFeed
import kotlin.math.abs
import kotlin.math.roundToInt

enum class LiveSortMode(val label: String) {
    COMMERCIAL_RESALE("💰 Mejor Reventa"),
    HIGHEST_DISCOUNT("🔥 Mayor % Dcto"),
    LOWEST_PRICE("🏷️ Menor Precio"),
    BIGGEST_SAVINGS("💵 Mayor Ahorro")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DealsScreen(
    feed: DealsFeed?,
    isLoading: Boolean,
    errorMsg: String?,
    currentFeedUrl: String,
    currentMinDiscount: Int,
    currentSyncMinutes: Int,
    currentGridColumns: Int,
    favorites: List<Deal>,
    liveResults: List<Deal>,
    isLiveSearchingFast: Boolean,
    isLiveSearchingFalabella: Boolean,
    lastLiveQuery: String,
    onToggleFavorite: (Deal) -> Boolean,
    onRunLiveSearch: (String) -> Unit,
    onChangeGridColumns: (Int) -> Unit,
    onRefresh: () -> Unit,
    onSaveSettings: (String, Int, Int) -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val focusManager = LocalFocusManager.current
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val feedGridState = rememberLazyGridState()
    val liveGridState = rememberLazyGridState()
    val favGridState = rememberLazyGridState()

    val autoCols = (configuration.screenWidthDp / 205).coerceIn(2, 5)
    val activeCols = if (currentGridColumns in 2..5) currentGridColumns else autoCols
    val isTablet = configuration.screenWidthDp >= 600

    // 0 = Liquidaciones, 1 = Buscador Multi-Tienda, 2 = Favoritos
    var activeTab by remember { mutableIntStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }

    // Estados Pestaña 0 (Liquidaciones)
    var selectedStore by remember { mutableStateOf("Todas") }
    var onlyVerified1P by remember { mutableStateOf(false) }
    var onlyNew by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    // Estados Pestaña 1 (Buscador Multi-Tienda en Vivo)
    var liveInput by remember { mutableStateOf(lastLiveQuery) }
    var liveStoreFilter by remember { mutableStateOf("Todas") }
    var liveOnly1P by remember { mutableStateOf(false) }
    var liveSortMode by remember { mutableStateOf(LiveSortMode.COMMERCIAL_RESALE) }

    // Estados Pestaña 2 (Favoritos)
    var favSearchQuery by remember { mutableStateOf("") }

    val favoriteIds = remember(favorites) { favorites.map { it.id }.toSet() }
    val deals = feed?.deals.orEmpty()
    val newCount = remember(deals) { deals.count { it.isNew } }

    // Mapa de precios actuales en vivo para comparar contra el snapshot guardado en Favoritos
    val currentLivePriceMap = remember(deals, liveResults) {
        val map = HashMap<String, Deal>(deals.size + liveResults.size)
        deals.forEach { map[it.id] = it }
        liveResults.forEach { map[it.id] = it }
        map
    }

    val stores = remember(deals) { listOf("Todas") + deals.map { it.store }.distinct().sorted() }
    val filteredDeals = remember(deals, selectedStore, onlyVerified1P, onlyNew, searchQuery) {
        deals.filter { d ->
            (selectedStore == "Todas" || d.store == selectedStore) &&
                (!onlyVerified1P || d.isVerifiedSeller) &&
                (!onlyNew || d.isNew) &&
                (searchQuery.isBlank() ||
                    d.title.contains(searchQuery, ignoreCase = true) ||
                    d.brand.contains(searchQuery, ignoreCase = true) ||
                    d.category.contains(searchQuery, ignoreCase = true))
        }
    }

    val liveStores = remember(liveResults) {
        listOf("Todas") + liveResults.map { it.store }.distinct().sorted()
    }
    val filteredLiveDeals = remember(liveResults, liveStoreFilter, liveOnly1P, liveSortMode) {
        val base = liveResults.filter { d ->
            (liveStoreFilter == "Todas" || d.store == liveStoreFilter) &&
                (!liveOnly1P || d.isVerifiedSeller)
        }
        when (liveSortMode) {
            LiveSortMode.COMMERCIAL_RESALE -> base.sortedWith(
                compareByDescending<Deal> { it.isHighResale }
                    .thenByDescending { it.discountPct }
                    .thenByDescending { it.resaleScore }
                    .thenBy { it.price }
            )
            LiveSortMode.HIGHEST_DISCOUNT -> base.sortedWith(
                compareByDescending<Deal> { it.discountPct }
                    .thenByDescending { it.isVerifiedSeller }
                    .thenBy { it.price }
            )
            LiveSortMode.LOWEST_PRICE -> base.sortedBy { it.price }
            LiveSortMode.BIGGEST_SAVINGS -> base.sortedByDescending { it.savings }
        }
    }

    val filteredFavorites = remember(favorites, favSearchQuery) {
        if (favSearchQuery.isBlank()) favorites
        else favorites.filter { d ->
            d.title.contains(favSearchQuery, ignoreCase = true) ||
                d.brand.contains(favSearchQuery, ignoreCase = true) ||
                d.store.contains(favSearchQuery, ignoreCase = true)
        }
    }

    val colLabel = if (currentGridColumns == 0) "⊞ Auto (${activeCols} col)" else "⊞ ${activeCols} col"
    val cycleColumns = {
        val next = when (currentGridColumns) {
            0 -> 2
            2 -> 3
            3 -> 4
            else -> 0
        }
        onChangeGridColumns(next)
    }

    fun handleToggleFavorite(deal: Deal) {
        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        val added = onToggleFavorite(deal)
        scope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(
                message = if (added) "❤️ Guardado en Favoritos: ${deal.title.take(36)}"
                else "Quitado de Favoritos: ${deal.title.take(36)}",
                duration = SnackbarDuration.Short
            )
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                when (activeTab) {
                                    0 -> "🔥 Cazador Comercial Perú (≥$currentMinDiscount% OFF)"
                                    1 -> "🌐 Buscador Multi-Tienda en Vivo"
                                    else -> "❤️ Mis Ofertas Guardadas (${favorites.size})"
                                },
                                fontWeight = FontWeight.Bold
                            )
                            when (activeTab) {
                                0 -> {
                                    val highCount = filteredDeals.count { it.isHighResale }
                                    val upd = feed?.updatedAt ?: ""
                                    Text(
                                        "${filteredDeals.size} ofertas ($highCount en dorado = 💰 alta reventa) • Mantén pulsado para ❤️ • $upd",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF94A3B8)
                                    )
                                }
                                1 -> {
                                    val statusText = when {
                                        isLiveSearchingFast -> "Consultando 14 tiendas (Hiraoka, Shopstar, Promart, Oechsle, PlazaVea, Coolbox, Falabella, Sodimac, Tottus...)"
                                        isLiveSearchingFalabella -> "${filteredLiveDeals.size} resultados • ⏳ Sumando Falabella, Sodimac y Tottus..."
                                        lastLiveQuery.isNotBlank() -> "${filteredLiveDeals.size} resultados en 14 tiendas para \"$lastLiveQuery\""
                                        else -> "Busca cualquier producto en vivo en 14 tiendas peruanas a la vez • Mantén pulsado para ❤️"
                                    }
                                    Text(statusText, style = MaterialTheme.typography.labelSmall, color = Color(0xFF94A3B8))
                                }
                                else -> {
                                    Text(
                                        "Ofertas guardadas tal cual (precio + enlace intacto) para comparar a futuro",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color(0xFF94A3B8)
                                    )
                                }
                            }
                        }
                    },
                    actions = {
                        if (activeTab == 0) {
                            IconButton(onClick = onRefresh, enabled = !isLoading) {
                                Icon(Icons.Default.Refresh, contentDescription = "Actualizar")
                            }
                        }
                        IconButton(onClick = { showSettings = true }) {
                            Icon(Icons.Default.Settings, contentDescription = "Configuración")
                        }
                    }
                )

                TabRow(selectedTabIndex = activeTab) {
                    Tab(
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        text = { Text("🔥 Liquidaciones", fontWeight = FontWeight.Bold) }
                    )
                    Tab(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        text = { Text("🌐 Multi-Tienda", fontWeight = FontWeight.Bold) }
                    )
                    Tab(
                        selected = activeTab == 2,
                        onClick = { activeTab = 2 },
                        text = { Text("❤️ Favoritos (${favorites.size})", fontWeight = FontWeight.Bold) }
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = if (isTablet) 14.dp else 8.dp)
        ) {
            when (activeTab) {
                0 -> {
                    // ================= PESTAÑA 0: TOP LIQUIDACIONES =================
                    if (isTablet) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 6.dp)
                        ) {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                items(stores) { store ->
                                    FilterChip(
                                        selected = selectedStore == store,
                                        onClick = { selectedStore = store },
                                        label = { Text(store) }
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = onlyNew,
                                        onClick = { onlyNew = !onlyNew },
                                        label = { Text("🆕 Nuevas ($newCount)", fontWeight = FontWeight.Bold) }
                                    )
                                }
                                item {
                                    FilterChip(
                                        selected = onlyVerified1P,
                                        onClick = { onlyVerified1P = !onlyVerified1P },
                                        leadingIcon = {
                                            Icon(Icons.Default.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
                                        },
                                        label = { Text("Solo 1P") }
                                    )
                                }
                                item {
                                    AssistChip(
                                        onClick = { showSettings = true },
                                        label = { Text("≥$currentMinDiscount% ✎", fontWeight = FontWeight.Bold) }
                                    )
                                }
                                item {
                                    AssistChip(onClick = cycleColumns, label = { Text(colLabel) })
                                }
                            }
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text("Filtrar en esta lista...") },
                                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                                singleLine = true,
                                modifier = Modifier.width(250.dp)
                            )
                        }
                    } else {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("Filtrar producto o marca en la lista...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                        )
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(vertical = 2.dp)
                        ) {
                            item {
                                FilterChip(
                                    selected = onlyNew,
                                    onClick = { onlyNew = !onlyNew },
                                    label = { Text("🆕 Nuevas ($newCount)", fontWeight = FontWeight.Bold) }
                                )
                            }
                            item {
                                AssistChip(
                                    onClick = { showSettings = true },
                                    label = { Text("≥ $currentMinDiscount% OFF ✎", fontWeight = FontWeight.Bold) }
                                )
                            }
                            item {
                                AssistChip(onClick = cycleColumns, label = { Text(colLabel) })
                            }
                            item {
                                FilterChip(
                                    selected = onlyVerified1P,
                                    onClick = { onlyVerified1P = !onlyVerified1P },
                                    leadingIcon = {
                                        Icon(Icons.Default.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text("Solo 1P") }
                                )
                            }
                            items(stores) { store ->
                                FilterChip(
                                    selected = selectedStore == store,
                                    onClick = { selectedStore = store },
                                    label = { Text(store) }
                                )
                            }
                        }
                    }

                    if (isLoading) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                    }

                    if (errorMsg != null) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF7F1D1D)),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        ) {
                            Text(
                                "Error al sincronizar: $errorMsg",
                                modifier = Modifier.padding(10.dp),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }

                    if (filteredDeals.isEmpty() && !isLoading) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                "No hay ofertas ≥ $currentMinDiscount% con este filtro.\nToca '≥ $currentMinDiscount% ✎' o usa '🌐 Multi-Tienda'.",
                                color = Color(0xFF94A3B8)
                            )
                        }
                    } else {
                        DealsGridWithScrollbarAndJumps(
                            deals = filteredDeals,
                            favoriteIds = favoriteIds,
                            livePriceMap = null,
                            gridState = feedGridState,
                            activeCols = activeCols,
                            isTablet = isTablet,
                            scope = scope,
                            onOpenOffer = { url ->
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            },
                            onToggleFavorite = { deal -> handleToggleFavorite(deal) },
                            onCompareSimilar = null
                        )
                    }
                }

                1 -> {
                    // ================= PESTAÑA 1: BUSCADOR MULTI-TIENDA =================
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp)
                    ) {
                        OutlinedTextField(
                            value = liveInput,
                            onValueChange = { liveInput = it },
                            placeholder = { Text("Ej: celular samsung, tv lg 65, taladro makita...") },
                            leadingIcon = { Icon(Icons.Default.TravelExplore, contentDescription = null) },
                            trailingIcon = {
                                if (liveInput.isNotEmpty()) {
                                    IconButton(onClick = { liveInput = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Limpiar")
                                    }
                                }
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            keyboardActions = KeyboardActions(
                                onSearch = {
                                    if (liveInput.isNotBlank()) {
                                        focusManager.clearFocus()
                                        liveStoreFilter = "Todas"
                                        onRunLiveSearch(liveInput)
                                    }
                                }
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                if (liveInput.isNotBlank()) {
                                    focusManager.clearFocus()
                                    liveStoreFilter = "Todas"
                                    onRunLiveSearch(liveInput)
                                }
                            },
                            enabled = liveInput.isNotBlank() && !isLiveSearchingFast,
                            modifier = Modifier.height(54.dp)
                        ) {
                            Icon(Icons.Default.Search, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Buscar", fontWeight = FontWeight.Bold)
                        }
                    }

                    val quickSuggestions = listOf(
                        "celular samsung",
                        "iphone",
                        "televisor 55",
                        "laptop lenovo",
                        "taladro makita",
                        "refrigeradora",
                        "audifonos bluetooth"
                    )
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(vertical = 2.dp)
                    ) {
                        items(quickSuggestions) { sug ->
                            SuggestionChip(
                                onClick = {
                                    liveInput = sug
                                    focusManager.clearFocus()
                                    liveStoreFilter = "Todas"
                                    onRunLiveSearch(sug)
                                },
                                label = { Text("🔎 $sug") }
                            )
                        }
                    }

                    if (liveResults.isNotEmpty()) {
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(vertical = 2.dp)
                        ) {
                            items(LiveSortMode.entries.toList()) { mode ->
                                FilterChip(
                                    selected = liveSortMode == mode,
                                    onClick = {
                                        liveSortMode = mode
                                        scope.launch { liveGridState.scrollToItem(0) }
                                    },
                                    label = { Text(mode.label) }
                                )
                            }
                            item {
                                AssistChip(onClick = cycleColumns, label = { Text(colLabel) })
                            }
                            item {
                                FilterChip(
                                    selected = liveOnly1P,
                                    onClick = { liveOnly1P = !liveOnly1P },
                                    leadingIcon = {
                                        Icon(Icons.Default.Verified, contentDescription = null, modifier = Modifier.size(16.dp))
                                    },
                                    label = { Text("Solo 1P") }
                                )
                            }
                            items(liveStores) { st ->
                                FilterChip(
                                    selected = liveStoreFilter == st,
                                    onClick = { liveStoreFilter = st },
                                    label = { Text(st) }
                                )
                            }
                        }
                    }

                    if (isLiveSearchingFast || isLiveSearchingFalabella) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
                    }

                    if (filteredLiveDeals.isEmpty() && !isLiveSearchingFast && !isLiveSearchingFalabella) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                if (lastLiveQuery.isBlank())
                                    "Escribe cualquier producto arriba (ej. \"celular samsung\") o toca una sugerencia\npara buscar en vivo en Saga Falabella, Promart, Oechsle, PlazaVea, Coolbox y Carsa."
                                else
                                    "No se encontraron resultados disponibles para \"$lastLiveQuery\".",
                                color = Color(0xFF94A3B8)
                            )
                        }
                    } else {
                        DealsGridWithScrollbarAndJumps(
                            deals = filteredLiveDeals,
                            favoriteIds = favoriteIds,
                            livePriceMap = null,
                            gridState = liveGridState,
                            activeCols = activeCols,
                            isTablet = isTablet,
                            scope = scope,
                            onOpenOffer = { url ->
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            },
                            onToggleFavorite = { deal -> handleToggleFavorite(deal) },
                            onCompareSimilar = null
                        )
                    }
                }

                else -> {
                    // ================= PESTAÑA 2: FAVORITOS (SNAPSHOTS PARA COMPARAR A FUTURO) =================
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                    ) {
                        OutlinedTextField(
                            value = favSearchQuery,
                            onValueChange = { favSearchQuery = it },
                            placeholder = { Text("Filtrar mis ofertas guardadas...") },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        AssistChip(onClick = cycleColumns, label = { Text(colLabel) })
                    }

                    if (filteredFavorites.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                "Aún no tienes ofertas en Favoritos.\nMantén presionado cualquier artículo (o toca su corazón 🤍)\npara guardar su precio, foto y enlace intactos y compararlos a futuro.",
                                color = Color(0xFF94A3B8)
                            )
                        }
                    } else {
                        DealsGridWithScrollbarAndJumps(
                            deals = filteredFavorites,
                            favoriteIds = favoriteIds,
                            livePriceMap = currentLivePriceMap,
                            gridState = favGridState,
                            activeCols = activeCols,
                            isTablet = isTablet,
                            scope = scope,
                            onOpenOffer = { url ->
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            },
                            onToggleFavorite = { deal -> handleToggleFavorite(deal) },
                            onCompareSimilar = { deal ->
                                val q = listOf(deal.brand, deal.title.split(" ").take(4).joinToString(" "))
                                    .filter { it.isNotBlank() }
                                    .joinToString(" ")
                                    .trim()
                                liveInput = q
                                liveStoreFilter = "Todas"
                                activeTab = 1
                                onRunLiveSearch(q)
                            }
                        )
                    }
                }
            }
        }
    }

    if (showSettings) {
        SettingsDialog(
            initialUrl = currentFeedUrl,
            initialMinDiscount = currentMinDiscount,
            initialSyncMinutes = currentSyncMinutes,
            onDismiss = { showSettings = false },
            onSave = { url, minDisc, syncMin ->
                onSaveSettings(url, minDisc, syncMin)
                showSettings = false
            }
        )
    }
}

@Composable
private fun DealsGridWithScrollbarAndJumps(
    deals: List<Deal>,
    favoriteIds: Set<String>,
    livePriceMap: Map<String, Deal>?,
    gridState: LazyGridState,
    activeCols: Int,
    isTablet: Boolean,
    scope: CoroutineScope,
    onOpenOffer: (String) -> Unit,
    onToggleFavorite: (Deal) -> Unit,
    onCompareSimilar: ((Deal) -> Unit)?
) {
    var trackHeightPx by remember { mutableIntStateOf(1) }
    val density = LocalDensity.current
    val thumbHeightDp = 48.dp
    val thumbHeightPx = with(density) { thumbHeightDp.toPx() }

    val scrollFraction by remember(deals.size, activeCols) {
        derivedStateOf {
            val total = deals.size
            if (total <= activeCols) 0f
            else {
                val visibleCount = gridState.layoutInfo.visibleItemsInfo.size.coerceAtLeast(activeCols)
                val maxIndex = (total - visibleCount).coerceAtLeast(1)
                (gridState.firstVisibleItemIndex.toFloat() / maxIndex.toFloat()).coerceIn(0f, 1f)
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(activeCols),
            state = gridState,
            horizontalArrangement = Arrangement.spacedBy(if (isTablet) 12.dp else 8.dp),
            verticalArrangement = Arrangement.spacedBy(if (isTablet) 12.dp else 8.dp),
            contentPadding = PaddingValues(top = 6.dp, bottom = 84.dp, end = 16.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            items(deals, key = { it.id }) { deal ->
                DealCardCompact(
                    deal = deal,
                    isFavorite = deal.id in favoriteIds,
                    liveMatch = livePriceMap?.get(deal.id),
                    isTablet = isTablet,
                    onOpenOffer = { onOpenOffer(deal.productUrl) },
                    onToggleFavorite = { onToggleFavorite(deal) },
                    onCompareSimilar = onCompareSimilar?.let { cb -> { cb(deal) } }
                )
            }
        }

        if (deals.size > activeCols * 2) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .fillMaxHeight()
                    .width(16.dp)
                    .padding(vertical = 8.dp)
                    .onSizeChanged { trackHeightPx = it.height.coerceAtLeast(1) }
                    .pointerInput(deals.size) {
                        detectTapGestures { offset ->
                            val frac = (offset.y / trackHeightPx.toFloat()).coerceIn(0f, 1f)
                            val target = (frac * (deals.size - 1)).roundToInt()
                                .coerceIn(0, deals.lastIndex)
                            scope.launch { gridState.scrollToItem(target) }
                        }
                    }
                    .pointerInput(deals.size) {
                        detectVerticalDragGestures { change, _ ->
                            change.consume()
                            val frac = (change.position.y / trackHeightPx.toFloat()).coerceIn(0f, 1f)
                            val target = (frac * (deals.size - 1)).roundToInt()
                                .coerceIn(0, deals.lastIndex)
                            scope.launch { gridState.scrollToItem(target) }
                        }
                    }
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxHeight()
                        .width(4.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color(0xFF334155))
                )
                val maxOffsetPx = (trackHeightPx - thumbHeightPx).coerceAtLeast(0f)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset { IntOffset(0, (scrollFraction * maxOffsetPx).roundToInt()) }
                        .width(8.dp)
                        .height(thumbHeightDp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(MaterialTheme.colorScheme.primary)
                )
            }
        }

        Column(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 20.dp, bottom = 14.dp)
        ) {
            SmallFloatingActionButton(
                onClick = { scope.launch { gridState.scrollToItem(0) } },
                shape = CircleShape,
                containerColor = Color(0xE61E293B),
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                Icon(Icons.Default.KeyboardDoubleArrowUp, contentDescription = "Ir al inicio")
            }
            SmallFloatingActionButton(
                onClick = {
                    if (deals.isNotEmpty()) {
                        scope.launch { gridState.scrollToItem(deals.lastIndex) }
                    }
                },
                shape = CircleShape,
                containerColor = Color(0xE61E293B),
                contentColor = MaterialTheme.colorScheme.primary
            ) {
                Icon(Icons.Default.KeyboardDoubleArrowDown, contentDescription = "Ir al final")
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DealCardCompact(
    deal: Deal,
    isFavorite: Boolean,
    liveMatch: Deal?,
    isTablet: Boolean = false,
    onOpenOffer: () -> Unit,
    onToggleFavorite: () -> Unit,
    onCompareSimilar: (() -> Unit)?
) {
    // Color distinto para artículos comerciales de alta probabilidad de reventa (sin grupo aparte)
    val cardBg = if (deal.isHighResale) Color(0xFF2B2112) else MaterialTheme.colorScheme.surface
    val cardBorder = when {
        deal.isHighResale -> BorderStroke(2.dp, Color(0xFFF59E0B))
        isFavorite -> BorderStroke(1.5.dp, Color(0xFFEF4444))
        else -> null
    }

    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = cardBg),
        border = cardBorder,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                onClick = onOpenOffer,
                onLongClick = onToggleFavorite
            )
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (isTablet) 175.dp else 135.dp)
                    .background(Color.White)
            ) {
                AsyncImage(
                    model = deal.imageUrl,
                    contentDescription = deal.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp)
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                ) {
                    if (deal.discountPct > 0) {
                        Surface(
                            color = Color(0xFFEF4444),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                "-${deal.discountPct}%",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    if (deal.isNew) {
                        Surface(
                            color = Color(0xFF0284C7),
                            shape = RoundedCornerShape(999.dp)
                        ) {
                            Text(
                                "🆕 NUEVA",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                if (deal.isHighResale) {
                    Surface(
                        color = Color(0xEB2B2112),
                        border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                        shape = RoundedCornerShape(5.dp),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                    ) {
                        Text(
                            "💰 REVENTA",
                            color = Color(0xFFFBBF24),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                if (deal.isVerifiedSeller) {
                    Surface(
                        color = Color(0xEB16A34A),
                        shape = RoundedCornerShape(5.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp)
                    ) {
                        Text(
                            "✅ 1P",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                        )
                    }
                }

                // Corazón indicador de Favorito (señal visual + clic rápido)
                Surface(
                    color = if (isFavorite) Color(0xEBDC2626) else Color(0xBF0F172A),
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .size(32.dp)
                ) {
                    IconButton(
                        onClick = onToggleFavorite,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            imageVector = if (isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                            contentDescription = if (isFavorite) "Quitar de Favoritos" else "Agregar a Favoritos",
                            tint = if (isFavorite) Color.White else Color(0xFFE2E8F0),
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Izquierda: MARCA | Derecha (a la misma altura): TIENDA
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        (deal.brand.ifBlank { deal.category }).uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (deal.isHighResale) Color(0xFFFBBF24) else MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 6.dp)
                    )
                    Surface(
                        color = Color(0xB30F172A),
                        border = BorderStroke(1.dp, Color(0xFF334155)),
                        shape = RoundedCornerShape(5.dp)
                    ) {
                        Text(
                            deal.store,
                            color = Color(0xFFE2E8F0),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Text(
                    deal.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        "S/ ${String.format("%.2f", deal.price)}",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.ExtraBold
                    )
                    if (deal.originalPrice > deal.price + 0.5) {
                        Text(
                            "S/ ${String.format("%.0f", deal.originalPrice)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFF94A3B8),
                            textDecoration = TextDecoration.LineThrough,
                            maxLines = 1
                        )
                    }
                }

                // Bloque de comparación futura (visible en la pestaña Favoritos)
                if (deal.savedAt.isNotBlank() && onCompareSimilar != null) {
                    val cmpText: String
                    val cmpColor: Color
                    if (liveMatch != null) {
                        val diff = liveMatch.price - deal.price
                        when {
                            diff < -0.1 -> {
                                cmpText = "📉 ¡Bajó más! Hoy: S/ ${String.format("%.2f", liveMatch.price)}"
                                cmpColor = Color(0xFF22C55E)
                            }
                            diff > 0.1 -> {
                                cmpText = "📈 Subió hoy a S/ ${String.format("%.2f", liveMatch.price)} (+S/ ${String.format("%.0f", abs(diff))})"
                                cmpColor = Color(0xFFFBBF24)
                            }
                            else -> {
                                cmpText = "⚖️ Mantiene precio hoy (S/ ${String.format("%.2f", liveMatch.price)})"
                                cmpColor = Color(0xFF38BDF8)
                            }
                        }
                    } else {
                        cmpText = "📌 Snapshot archivado (enlace activo)"
                        cmpColor = Color(0xFF94A3B8)
                    }

                    Surface(
                        color = Color(0x330F172A),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(6.dp)) {
                            Text(
                                "Guardado: ${deal.savedAt}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFFCBD5E1)
                            )
                            Text(
                                cmpText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = cmpColor
                            )
                        }
                    }
                }

                Text(
                    deal.details,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF94A3B8),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (onCompareSimilar != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp)
                    ) {
                        Button(
                            onClick = onOpenOffer,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(13.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("Enlace", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(
                            onClick = onCompareSimilar,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(34.dp)
                        ) {
                            Text("🔎 Comparar", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    Button(
                        onClick = onOpenOffer,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .padding(top = 2.dp)
                            .clip(RoundedCornerShape(8.dp))
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            "Ver oferta",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsDialog(
    initialUrl: String,
    initialMinDiscount: Int,
    initialSyncMinutes: Int,
    onDismiss: () -> Unit,
    onSave: (String, Int, Int) -> Unit
) {
    var url by remember { mutableStateOf(initialUrl) }
    var minDisc by remember { mutableStateOf(initialMinDiscount.coerceIn(40, 95)) }
    var minDiscText by remember { mutableStateOf(initialMinDiscount.coerceIn(40, 95).toString()) }
    var syncMinutes by remember { mutableStateOf(initialSyncMinutes) }

    val presets = listOf(40, 50, 60, 70, 80)
    val intervals = listOf(15 to "15 min", 30 to "30 min", 60 to "1 hora", 120 to "2 h")

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configuración Comercial") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Descuento mínimo (Liquidaciones): ≥ $minDisc% OFF",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Slider(
                    value = minDisc.toFloat(),
                    onValueChange = {
                        val v = it.toInt().coerceIn(40, 95)
                        minDisc = v
                        minDiscText = v.toString()
                    },
                    valueRange = 40f..95f
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { p ->
                        FilterChip(
                            selected = minDisc == p,
                            onClick = {
                                minDisc = p
                                minDiscText = p.toString()
                            },
                            label = { Text("$p%") }
                        )
                    }
                }
                OutlinedTextField(
                    value = minDiscText,
                    onValueChange = { txt ->
                        val digits = txt.filter { ch -> ch.isDigit() }.take(2)
                        minDiscText = digits
                        digits.toIntOrNull()?.let { v ->
                            if (v in 40..95) minDisc = v
                        }
                    },
                    label = { Text("Porcentaje exacto (40 - 95)") },
                    singleLine = true
                )

                Text(
                    "Actualización en 2do plano",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    intervals.forEach { (mins, label) ->
                        FilterChip(
                            selected = syncMinutes == mins,
                            onClick = { syncMinutes = mins },
                            label = { Text(label) }
                        )
                    }
                }

                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL de deals.json") },
                    singleLine = false
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val finalDisc = minDiscText.toIntOrNull()?.coerceIn(40, 95) ?: minDisc
                onSave(url, finalDisc, syncMinutes)
            }) { Text("Guardar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
