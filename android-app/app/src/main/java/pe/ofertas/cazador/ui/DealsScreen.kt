package pe.ofertas.cazador.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import pe.ofertas.cazador.model.Deal
import pe.ofertas.cazador.model.DealsFeed

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DealsScreen(
    feed: DealsFeed?,
    isLoading: Boolean,
    errorMsg: String?,
    currentFeedUrl: String,
    currentMinDiscount: Int,
    onRefresh: () -> Unit,
    onSaveSettings: (String, Int) -> Unit
) {
    val context = LocalContext.current
    var selectedStore by remember { mutableStateOf("Todas") }
    var onlyVerified1P by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var showSettings by remember { mutableStateOf(false) }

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

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("🔥 Cazador Comercial PE", fontWeight = FontWeight.Bold)
                        if (feed != null) {
                            val blockedInfo = if (feed.rejectedFakeCount > 0) " • 🛡️ ${feed.rejectedFakeCount} falsos bloq." else ""
                            Text(
                                "${filteredDeals.size} ofertas • ${feed.updatedAt}$blockedInfo",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF94A3B8)
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh, enabled = !isLoading) {
                        Icon(Icons.Default.Refresh, contentDescription = "Actualizar")
                    }
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Configuración")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 12.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Buscar producto, marca o SKU...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
            )

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(vertical = 4.dp)
            ) {
                item {
                    FilterChip(
                        selected = onlyVerified1P,
                        onClick = { onlyVerified1P = !onlyVerified1P },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Verified,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text("Solo 1P Oficial") }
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

            if (isLoading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp))
            }

            if (errorMsg != null) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF7F1D1D)),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)
                ) {
                    Text(
                        "Error al sincronizar: $errorMsg",
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (filteredDeals.isEmpty() && !isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "No hay ofertas con este filtro.\nToca 🔄 para actualizar.",
                        color = Color(0xFF94A3B8)
                    )
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 8.dp)
                ) {
                    items(filteredDeals, key = { it.id }) { deal ->
                        DealCard(
                            deal = deal,
                            onOpenOffer = {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(deal.productUrl))
                                context.startActivity(intent)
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
            onDismiss = { showSettings = false },
            onSave = { url, minDisc ->
                onSaveSettings(url, minDisc)
                showSettings = false
            }
        )
    }
}

@Composable
private fun DealCard(deal: Deal, onOpenOffer: () -> Unit) {
    Card(
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .background(Color.White)
            ) {
                AsyncImage(
                    model = deal.imageUrl,
                    contentDescription = deal.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp)
                )
                Surface(
                    color = Color(0xFFEF4444),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                ) {
                    Text(
                        "-${deal.discountPct}%",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                Surface(
                    color = Color(0xCC0F172A),
                    shape = RoundedCornerShape(6.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp)
                ) {
                    Text(
                        deal.store,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
                if (deal.isVerifiedSeller) {
                    Surface(
                        color = Color(0xEB16A34A),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                    ) {
                        Text(
                            "✅ 1P Oficial",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (deal.brand.isNotBlank()) {
                    Text(
                        deal.brand.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    deal.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "S/ ${String.format("%.2f", deal.price)}",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        "S/ ${String.format("%.2f", deal.originalPrice)}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFF94A3B8),
                        textDecoration = TextDecoration.LineThrough
                    )
                }
                Text(
                    deal.details,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF94A3B8)
                )
                Button(
                    onClick = onOpenOffer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .clip(RoundedCornerShape(8.dp))
                ) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Ver oferta", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun SettingsDialog(
    initialUrl: String,
    initialMinDiscount: Int,
    onDismiss: () -> Unit,
    onSave: (String, Int) -> Unit
) {
    var url by remember { mutableStateOf(initialUrl) }
    var minDiscText by remember { mutableStateOf(initialMinDiscount.toString()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Configuración") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("URL de deals.json (GitHub Raw)") },
                    singleLine = false
                )
                OutlinedTextField(
                    value = minDiscText,
                    onValueChange = { minDiscText = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Descuento mínimo (%)") },
                    singleLine = true
                )
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val disc = minDiscText.toIntOrNull()?.coerceIn(10, 95) ?: 60
                onSave(url, disc)
            }) { Text("Guardar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}
