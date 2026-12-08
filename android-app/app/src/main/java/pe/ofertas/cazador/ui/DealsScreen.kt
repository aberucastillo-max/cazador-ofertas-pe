package pe.ofertas.cazador.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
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
import kotlin.math.roundToInt

enum class LiveSortMode(val label: String) {
    HIGHEST_DISCOUNT("🔥 Mayor % Dcto"),
    LOWEST_PRICE("💰 Menor Precio"),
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
    liveResults: List<Deal>,
    isLiveSearchingFast: Boolean,
    isLiveSearchingFalabella: Boolean,
    lastLiveQuery: String,
    onRunLiveSearch: (String) -> Unit,
    onChangeGridColumns: (Int) -> Unit,
    onRefresh: () -> Unit,
    onSaveSettings: (String, Int, Int) -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    val feedGridState = rememberLazyGridState()
    val liveGridState = rememberLazyGridState()

    val autoCols = (configuration.screenWidthDp / 205).coerceIn(2, 5)
    val activeCols = if (currentGridColumns in 2..5) currentGridColumns else autoCols
    val isTablet = configuration.screenWidthDp >= 600

    // 0 = Top Liquidaciones (Feed Horario), 1 = Buscador Independiente Multi-Tienda
    var activeTab by remember { mutableIntStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }

    // Estados Pestaña 0 (Feed Horario)
    var selectedStore by remember { mutableStateOf("Todas") }
    var onlyVerified1P by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }

    // Estados Pestaña 1 (Buscador Multi-Tienda en Vivo)
    var liveInput by remember { mutableStateOf(lastLiveQuery) }
    var liveStoreFilter by remember { mutableStateOf("Todas") }
    var liveOnly1P by remember { mutableStateOf(false) }
    var liveSortMode by remember { mutableStateOf(LiveSortMode.HIGHEST_DISCOUNT) }

    val deals = feed?.deals.orEmpty()
    val stores = remember(deals) { listOf("Todas") + deals.map { it.store }.distinct().sorted() }
    val filteredDeals = remember(deals, selectedStore, onlyVerified1P, searchQuery) {
        deals.filter { d ->
            (selectedStore == "Todas" || d.store == selectedStore) &&
                (!onlyVerified1P || d.isVerifiedSeller) &&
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
            LiveSortMode.HIGHEST_DISCOUNT -> base.sortedWith(
                compareByDescending<Deal> { it.discountPct }
                    .thenByDescending { it.isVerifiedSeller }
                    .thenBy { it.price }
            )
            LiveSortMode.LOWEST_PRICE -> base.sortedBy { it.price }
            LiveSortMode.BIGGEST_SAVINGS -> base.sortedByDescending { it.savings }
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

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                if (activeTab == 0) "🔥 Cazador de Ofertas Perú (≥$currentMinDiscount% OFF)"
                                else "🌐 Buscador Multi-Tienda en Vivo",
                                fontWeight = FontWeight.Bold
                            )
                            if (activeTab == 0 && feed != null) {
                                val blockedInfo = if (feed.rejectedFakeCount > 0) " • 🛡️ ${feed.rejectedFakeCount} falsos bloq." else ""
                                Text(
                                    "Actualizado: ${feed.updatedAt} • ${filteredDeals.size} ofertas$blockedInfo",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF94A3B8)
                                )
                            } else if (activeTab == 1) {
                                val statusText = when {
                                    isLiveSearchingFast -> "Buscando en Promart, Oechsle, PlazaVea, Coolbox, Carsa y Falabella..."
                                    isLiveSearchingFalabella -> "${filteredLiveDeals.size} resultados • ⏳ Sumando Saga Falabella..."
                                    lastLiveQuery.isNotBlank() -> "${filteredLiveDeals.size} resultados en todas las tiendas para \"$lastLiveQuery\""
                                    else -> "Busca cualquier producto en vivo en 6 tiendas peruanas a la vez"
                                }
                                Text(
                                    statusText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF94A3B8)
                                )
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
                        text = { Text("🔥 Top Liquidaciones", fontWeight = FontWeight.Bold) }
                    )
                    Tab(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        text = { Text("🌐 Buscar en Todas las Tiendas", fontWeight = FontWeight.Bold) }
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
            if (activeTab == 0) {
                // ================= PESTAÑA 0: TOP LIQUIDACIONES (FEED HORARIO) =================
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
                            "No hay ofertas ≥ $currentMinDiscount% con este filtro.\nToca '≥ $currentMinDiscount% ✎' o usa la pestaña '🌐 Buscar en Todas las Tiendas'.",
                            color = Color(0xFF94A3B8)
                        )
                    }
                } else {
                    DealsGridWithScrollbarAndJumps(
                        deals = filteredDeals,
                        gridState = feedGridState,
                        activeCols = activeCols,
                        isTablet = isTablet,
                        scope = scope,
                        onOpenOffer = { url ->
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    )
                }
            } else {
                // ================= PESTAÑA 1: BUSCADOR INDEPENDIENTE MULTI-TIENDA =================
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

                // Sugerencias rápidas de búsqueda comercial en 1 toque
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

                // Filtros de ordenamiento, tienda y columnas para los resultados en vivo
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
                        gridState = liveGridState,
                        activeCols = activeCols,
                        isTablet = isTablet,
                        scope = scope,
                        onOpenOffer = { url ->
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    )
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
    gridState: LazyGridState,
    activeCols: Int,
    isTablet: Boolean,
    scope: CoroutineScope,
    onOpenOffer: (String) -> Unit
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
                    isTablet = isTablet,
                    onOpenOffer = { onOpenOffer(deal.productUrl) }
                )
            }
        }

        // Barra de desplazamiento interactiva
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

        // Botones para ir al Inicio (⇈) y al Final (⇊) de la lista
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

@Composable
private fun DealCardCompact(deal: Deal, isTablet: Boolean = false, onOpenOffer: () -> Unit) {
    Card(
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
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
                if (deal.discountPct > 0) {
                    Surface(
                        color = Color(0xFFEF4444),
                        shape = RoundedCornerShape(999.dp),
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(6.dp)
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
                Surface(
                    color = Color(0xCC0F172A),
                    shape = RoundedCornerShape(5.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                ) {
                    Text(
                        deal.store,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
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
            }

            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    (deal.brand.ifBlank { deal.category }).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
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
                Text(
                    deal.details,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF94A3B8),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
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
                    "Descuento mínimo (Top Liquidaciones): ≥ $minDisc% OFF",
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
