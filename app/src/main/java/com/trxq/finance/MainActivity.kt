package com.trxq.finance

import android.content.ContentValues
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.trxq.finance.data.AppDatabase
import com.trxq.finance.data.Transaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.text.NumberFormat
import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale

// --- PALET WARNA ---
val PrimaryBlue = Color(0xFF4A54E1)
val DarkBlue = Color(0xFF6A46E0)
val BackgroundGray = Color(0xFFF8F9FA)
val IncomeGreen = Color(0xFF4CAF50)
val ExpenseRed = Color(0xFFF44336)
val TextGray = Color(0xFF888888)
val OrangeExpense = Color(0xFFFFA726)
// -------------------

// --- DAFTAR MOTOR ---
val VEHICLES = listOf("PCX", "Scoopy")
val VEHICLE_ICONS = mapOf(
    "PCX" to "🏍️",
    "Scoopy" to "🛵"
)
val SPAREPART_CATEGORIES = listOf(
    "Oli" to "🛢️",
    "Ban" to "⚫",
    "Servis Rutin" to "🔧",
    "Servis Besar" to "🛠️",
    "Aksesoris" to "✨",
    "Sparepart Mesin" to "⚙️",
    "Kelistrikan" to "🔋",
    "Lainnya" to "📦"
)
// ---------------------

// --- FUNGSI BANTUAN ---
fun formatRibuan(n: Long): String =
    NumberFormat.getNumberInstance(Locale("id", "ID")).format(n)

fun formatInputRibuan(input: String): String {
    val digits = input.filter { it.isDigit() }
    if (digits.isEmpty()) return ""
    return try {
        formatRibuan(digits.toLong())
    } catch (e: NumberFormatException) {
        input
    }
}

private fun monthKey(m: YearMonth) = m.toString()

val YearMonthSaver = Saver<YearMonth, String>(
    save = { it.toString() },
    restore = { YearMonth.parse(it) }
)

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        val prefs = newBase.getSharedPreferences("Settings", Context.MODE_PRIVATE)
        val language = prefs.getString("My_Lang", "in") ?: "in"
        val locale = Locale(language)
        Locale.setDefault(locale)
        val config = Configuration(newBase.resources.configuration)
        config.setLocale(locale)
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val dao = AppDatabase.get(this).transactionDao()
        setContent {
            val vm = remember { FinanceViewModel(dao) }
            var refreshKey by remember { mutableStateOf(0) }

            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = PrimaryBlue,
                    background = BackgroundGray,
                    surface = Color.White
                )
            ) {
                key(refreshKey) {
                    FinanceApp(
                        context = this,
                        vm = vm,
                        onLanguageChange = { lang ->
                            val prefs = getSharedPreferences("Settings", Context.MODE_PRIVATE)
                            prefs.edit().putString("My_Lang", lang).apply()
                            val locale = Locale(lang)
                            Locale.setDefault(locale)
                            val config = Configuration(resources.configuration)
                            config.setLocale(locale)
                            resources.updateConfiguration(config, resources.displayMetrics)
                            refreshKey++
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun FinanceApp(context: Context, vm: FinanceViewModel, onLanguageChange: (String) -> Unit) {
    val all by vm.transactions.collectAsState(initial = emptyList())
    var month by rememberSaveable(stateSaver = YearMonthSaver) { mutableStateOf(YearMonth.now()) }
    var tab by rememberSaveable { mutableStateOf(0) }
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Transaction?>(null) }

    val current = all.filter { it.date.startsWith(monthKey(month)) }
    val income = current.filter { it.type == "Pemasukan" }.sumOf { it.amount }
    val expense = current.filter { it.type == "Pengeluaran" }.sumOf { it.amount }

    Scaffold(
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                // Semua ikon di bawah tersedia di material-icons-core
                val navItems = listOf(
                    Triple(stringResource(id = R.string.nav_summary), Icons.Default.Home, 0),
                    Triple(stringResource(id = R.string.nav_transactions), Icons.Default.List, 1),
                    Triple("Motor", Icons.Default.Build, 2),
                    Triple(stringResource(id = R.string.nav_report), Icons.Default.Menu, 3),
                    Triple(stringResource(id = R.string.settings), Icons.Default.Settings, 4)
                )
                navItems.forEach { (label, icon, index) ->
                    NavigationBarItem(
                        selected = tab == index,
                        onClick = { tab = index },
                        icon = { Icon(icon, contentDescription = label) },
                        label = { Text(label, fontSize = 10.sp) }
                    )
                }
            }
        },
        floatingActionButton = {
            if (tab == 0 || tab == 1) {
                FloatingActionButton(onClick = { showAdd = true }, containerColor = PrimaryBlue) {
                    Icon(Icons.Default.Add, contentDescription = "Add", tint = Color.White)
                }
            }
        },
        floatingActionButtonPosition = FabPosition.End
    ) { pad ->
        Column(Modifier.fillMaxSize().background(BackgroundGray).padding(pad)) {
            when (tab) {
                0 -> {
                    // --- LAYAR RINGKASAN ---
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                        contentPadding = PaddingValues(top = 16.dp, bottom = 100.dp)
                    ) {
                        item {
                            Text(stringResource(id = R.string.app_title), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                            Spacer(modifier = Modifier.height(12.dp))
                            MonthPicker(month) { month = it }
                        }
                        item {
                            Card(
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = Color.Transparent)
                            ) {
                                Box(modifier = Modifier.background(Brush.linearGradient(colors = listOf(PrimaryBlue, DarkBlue))).padding(24.dp).fillMaxWidth()) {
                                    Column {
                                        Text(stringResource(id = R.string.total_balance), color = Color.White.copy(alpha = 0.8f), fontSize = 14.sp)
                                        Text("Rp ${formatRibuan(income - expense)}", color = Color.White, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                                        Spacer(modifier = Modifier.height(24.dp))
                                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Column {
                                                Text(stringResource(id = R.string.income), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                                                Text("Rp ${formatRibuan(income)}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                            }
                                            Column(horizontalAlignment = Alignment.End) {
                                                Text(stringResource(id = R.string.expense), color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                                                Text("Rp ${formatRibuan(expense)}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(24.dp))
                        }
                        item {
                            Text(stringResource(id = R.string.comparison), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(12.dp))
                            BarCompare(income, expense)
                            Spacer(modifier = Modifier.height(24.dp))
                        }
                        item {
                            Text(stringResource(id = R.string.chart_6_months), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(12.dp))
                            MonthlyChart(all, month)
                            Spacer(modifier = Modifier.height(24.dp))
                        }
                        item {
                            Text(stringResource(id = R.string.recent_transactions), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            Spacer(modifier = Modifier.height(12.dp))
                        }
                        items(current.take(5), key = { it.id }) { item ->
                            TransactionItemCard(item = item, onClick = { editing = item }, onDelete = { vm.delete(item) })
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                }
                1 -> {
                    // --- LAYAR TRANSAKSI ---
                    Column(Modifier.padding(16.dp)) {
                        MonthPicker(month) { month = it }
                        LazyColumn(contentPadding = PaddingValues(bottom = 80.dp)) {
                            items(current, key = { it.id }) { item ->
                                TransactionItemCard(item = item, onClick = { editing = item }, onDelete = { vm.delete(item) })
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                        }
                    }
                }
                2 -> {
                    // --- LAYAR MOTOR (PCX & SCOOPY) ---
                    MotorScreen(all = all, month = month, vm = vm, onMonthChange = { month = it })
                }
                3 -> {
                    // --- LAYAR LAPORAN (STATISTICS) ---
                    val filterTypeState = rememberSaveable { mutableStateOf("Bulanan") }
                    val selectedCategoryState = rememberSaveable { mutableStateOf<String?>(null) }
                    val filterType by filterTypeState
                    val selectedCategory by selectedCategoryState

                    LaunchedEffect(filterType, month) { selectedCategoryState.value = null }

                    val filteredData = when (filterType) {
                        "Harian" -> current.filter { it.date == LocalDate.now().toString() }
                        "Mingguan" -> {
                            val today = LocalDate.now()
                            val todayWeekOfMonth = ((today.dayOfMonth - 1) / 7) + 1
                            val viewingCurrentMonth = YearMonth.from(today) == month
                            current.filter {
                                val d = LocalDate.parse(it.date)
                                if (viewingCurrentMonth) {
                                    ((d.dayOfMonth - 1) / 7) + 1 == todayWeekOfMonth
                                } else true
                            }
                        }
                        else -> current
                    }
                    val totalFilteredExpense = filteredData.filter { it.type == "Pengeluaran" }.sumOf { it.amount }

                    Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
                        Text("Statistics", fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                        Spacer(modifier = Modifier.height(16.dp))
                        MonthPicker(month) { month = it }
                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth().background(Color.White, RoundedCornerShape(12.dp)).padding(4.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            listOf("Harian", "Mingguan", "Bulanan").forEach { filter ->
                                val isSelected = filterType == filter
                                Box(
                                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).clickable { filterTypeState.value = filter }.padding(vertical = 10.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(filter, fontSize = 14.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal, color = if (isSelected) PrimaryBlue else TextGray)
                                        if (isSelected) {
                                            Spacer(modifier = Modifier.height(4.dp))
                                            Box(Modifier.width(24.dp).height(2.dp).background(PrimaryBlue, RoundedCornerShape(2.dp)))
                                        }
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(24.dp))

                        Text("TOTAL PENGELUARAN (${filterType.uppercase()})", fontSize = 12.sp, color = TextGray, fontWeight = FontWeight.Bold, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                        Text("Rp ${formatRibuan(totalFilteredExpense)}", fontSize = 32.sp, fontWeight = FontWeight.Bold, color = Color.Black, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
                        Spacer(modifier = Modifier.height(24.dp))

                        val cats = mutableMapOf<String, Long>()
                        filteredData.filter { it.type == "Pengeluaran" }.forEach { tx ->
                            cats[tx.category] = (cats[tx.category] ?: 0L) + tx.amount
                        }
                        val chartColors = listOf(Color(0xFF5B8DEF), Color(0xFF9C27B0), Color(0xFFFFCA28), Color(0xFF00BFA5), Color(0xFFFF7043), Color(0xFFE65B78))

                        if (cats.isNotEmpty() && totalFilteredExpense > 0) {
                            Box(modifier = Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                                Canvas(modifier = Modifier.size(200.dp)) {
                                    val strokeWidth = 45.dp.toPx()
                                    var startAngle = -90f
                                    cats.entries.forEachIndexed { index, entry ->
                                        val sweepAngle = (entry.value.toFloat() / totalFilteredExpense.toFloat()) * 360f
                                        val isSelected = selectedCategory == entry.key
                                        val color = chartColors[index % chartColors.size]
                                        drawArc(
                                            color = if (selectedCategory == null || isSelected) color else color.copy(alpha = 0.3f),
                                            startAngle = startAngle,
                                            sweepAngle = sweepAngle,
                                            useCenter = false,
                                            topLeft = Offset(strokeWidth / 2, strokeWidth / 2),
                                            size = Size(size.width - strokeWidth, size.height - strokeWidth),
                                            style = Stroke(width = if (isSelected) strokeWidth + 10f else strokeWidth, cap = StrokeCap.Butt)
                                        )
                                        startAngle += sweepAngle
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(24.dp))

                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                cats.entries.toList().chunked(2).forEach { rowItems ->
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                        rowItems.forEach { entry ->
                                            val globalIndex = cats.keys.toList().indexOf(entry.key)
                                            val color = chartColors[globalIndex % chartColors.size]
                                            val isSelected = selectedCategory == entry.key
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(if (isSelected) color.copy(alpha = 0.1f) else Color.Transparent)
                                                    .border(1.dp, if (isSelected) color else Color.Transparent, RoundedCornerShape(8.dp))
                                                    .clickable { selectedCategoryState.value = if (selectedCategory == entry.key) null else entry.key }
                                                    .padding(8.dp)
                                            ) {
                                                Box(Modifier.size(12.dp).clip(CircleShape).background(color))
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Column {
                                                    Text(entry.key, fontSize = 12.sp, color = if (isSelected) color else TextGray, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
                                                    Text("Rp ${formatRibuan(entry.value)}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                                                }
                                            }
                                        }
                                        if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }

                            if (selectedCategory != null) {
                                Spacer(modifier = Modifier.height(32.dp))
                                Text("Rincian $selectedCategory", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                                Spacer(modifier = Modifier.height(12.dp))
                                filteredData.filter { it.category == selectedCategory && it.type == "Pengeluaran" }.forEach { tx ->
                                    Card(shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Box(Modifier.size(40.dp).clip(CircleShape).background(BackgroundGray), contentAlignment = Alignment.Center) {
                                                Text(categoryIcon(tx.category), fontSize = 20.sp)
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(tx.note.ifBlank { "Tanpa Catatan" }, fontWeight = FontWeight.Medium, fontSize = 14.sp)
                                                Text(tx.date, fontSize = 12.sp, color = TextGray)
                                            }
                                            Text("-Rp ${formatRibuan(tx.amount)}", fontWeight = FontWeight.Bold, color = ExpenseRed, fontSize = 14.sp)
                                        }
                                    }
                                }
                            }
                        } else {
                            Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                                Text("Belum ada data pengeluaran.", color = TextGray)
                            }
                        }
                        Spacer(modifier = Modifier.height(32.dp))
                    }
                }
                4 -> {
                    // --- LAYAR PENGATURAN ---
                    SettingsScreen(context = context, vm = vm, currentMonth = month, onLanguageChange = onLanguageChange)
                }
            }
        }
    }

    if (showAdd) {
        TransactionDialog(null, save = { type, amount, cat, note, date, vehicle ->
            vm.add(type, amount, cat, note, date, vehicle); showAdd = false
        }, dismiss = { showAdd = false })
    }
    editing?.let { item ->
        TransactionDialog(item, save = { type, amount, cat, note, date, vehicle ->
            vm.update(item.copy(type = type, amount = amount, category = cat, note = note, date = date, vehicle = vehicle)); editing = null
        }, dismiss = { editing = null })
    }
}

// ==================================================================
// ==== LAYAR MOTOR (PCX & SCOOPY) ==================================
// ==================================================================
@Composable
fun MotorScreen(
    all: List<Transaction>,
    month: YearMonth,
    vm: FinanceViewModel,
    onMonthChange: (YearMonth) -> Unit
) {
    val current = all.filter { it.date.startsWith(monthKey(month)) }
    val motorTx = current.filter { it.vehicle in VEHICLES }

    val perMotor = VEHICLES.associateWith { v ->
        motorTx.filter { it.vehicle == v }.sortedByDescending { it.date }
    }
    val totalPerMotor = perMotor.mapValues { (_, list) -> list.sumOf { it.amount } }
    val grandTotal = totalPerMotor.values.sum()

    var showAddMotor by remember { mutableStateOf(false) }
    var editingMotor by remember { mutableStateOf<Transaction?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 16.dp, bottom = 100.dp)
    ) {
        item {
            Text("Sparepart Motor", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.Black)
            Spacer(Modifier.height(4.dp))
            Text("Ringkasan pembelian sparepart per motor", fontSize = 12.sp, color = TextGray)
            Spacer(Modifier.height(8.dp))
            MonthPicker(month, onMonthChange)
            Spacer(Modifier.height(8.dp))
        }

        // Total keseluruhan
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                colors = CardDefaults.cardColors(containerColor = Color.Transparent)
            ) {
                Box(
                    Modifier
                        .background(Brush.linearGradient(listOf(Color(0xFF3F51B5), Color(0xFF9C27B0))))
                        .padding(20.dp)
                        .fillMaxWidth()
                ) {
                    Column {
                        Text("Total Pengeluaran Motor", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
                        Text("Rp ${formatRibuan(grandTotal)}", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "${motorTx.size} pembelian • ${month.month.name.lowercase().replaceFirstChar { it.uppercase() }} ${month.year}",
                            color = Color.White.copy(alpha = 0.75f), fontSize = 11.sp
                        )
                    }
                }
            }
        }

        // Kartu per motor
        items(VEHICLES) { v ->
            val total = totalPerMotor[v] ?: 0L
            val count = perMotor[v]?.size ?: 0
            Card(
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White)
            ) {
                Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(56.dp)
                            .background(if (v == "PCX") PrimaryBlue else OrangeExpense, RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) { Text(VEHICLE_ICONS[v] ?: "🏍️", fontSize = 28.sp) }
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(v, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color.Black)
                        Text("$count pembelian bulan ini", fontSize = 12.sp, color = TextGray)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Rp ${formatRibuan(total)}", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = ExpenseRed)
                        Text("Total", fontSize = 10.sp, color = TextGray)
                    }
                }
            }
        }

        // Tombol tambah
        item {
            Button(
                onClick = { showAddMotor = true },
                modifier = Modifier.fillMaxWidth().height(52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Catat Pembelian Sparepart", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(24.dp))
        }

        // Perbandingan
        if (grandTotal > 0) {
            item {
                Text("Perbandingan Pengeluaran", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                MotorCompareBars(totalPerMotor)
                Spacer(modifier = Modifier.height(24.dp))
            }
        }

        // Riwayat per motor
        items(VEHICLES) { v ->
            val list = perMotor[v].orEmpty()
            if (list.isNotEmpty()) {
                Text("Riwayat ${VEHICLE_ICONS[v]} $v", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(8.dp))
                list.forEach { tx ->
                    MotorTxCard(tx = tx, onClick = { editingMotor = tx }, onDelete = { vm.delete(tx) })
                    Spacer(modifier = Modifier.height(8.dp))
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }

        // Empty state
        if (motorTx.isEmpty()) {
            item {
                Box(
                    Modifier.fillMaxWidth().height(200.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("🏍️", fontSize = 48.sp)
                        Spacer(Modifier.height(8.dp))
                        Text("Belum ada pembelian sparepart", color = TextGray)
                        Text("bulan ini", color = TextGray, fontSize = 12.sp)
                    }
                }
            }
        }
    }

    if (showAddMotor) {
        MotorDialog(null, save = { amount, cat, note, date, vehicle ->
            vm.add("Pengeluaran", amount, cat, note, date, vehicle)
            showAddMotor = false
        }, dismiss = { showAddMotor = false })
    }
    editingMotor?.let { tx ->
        MotorDialog(tx, save = { amount, cat, note, date, vehicle ->
            vm.update(tx.copy(amount = amount, category = cat, note = note, date = date, vehicle = vehicle))
            editingMotor = null
        }, dismiss = { editingMotor = null })
    }
}

@Composable
fun MotorCompareBars(totalPerMotor: Map<String, Long>) {
    val max = (totalPerMotor.values.maxOrNull() ?: 0L).coerceAtLeast(1L)
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            VEHICLES.forEach { v ->
                val value = totalPerMotor[v] ?: 0L
                val color = if (v == "PCX") PrimaryBlue else OrangeExpense
                Column {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("${VEHICLE_ICONS[v]} $v", fontSize = 12.sp, color = TextGray, fontWeight = FontWeight.Medium)
                        Text("Rp ${formatRibuan(value)}", fontSize = 12.sp, color = Color.Black, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(4.dp))
                    Box(
                        Modifier.fillMaxWidth().height(12.dp)
                            .background(Color.LightGray.copy(alpha = 0.3f), RoundedCornerShape(6.dp))
                    ) {
                        Box(
                            Modifier.fillMaxWidth((value.toFloat() / max).coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .background(color, RoundedCornerShape(6.dp))
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MotorTxCard(tx: Transaction, onClick: () -> Unit, onDelete: () -> Unit) {
    var showConfirm by remember { mutableStateOf(false) }
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        modifier = Modifier.fillMaxWidth().clickable { onClick() }
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).background(BackgroundGray, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(sparepartIcon(tx.category), fontSize = 22.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(tx.category, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(tx.note.ifBlank { "—" }, fontSize = 12.sp, color = TextGray, maxLines = 1)
                Text(tx.date, fontSize = 11.sp, color = TextGray)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("-Rp ${formatRibuan(tx.amount)}", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = ExpenseRed)
                TextButton(
                    onClick = { showConfirm = true },
                    contentPadding = PaddingValues(0.dp),
                    modifier = Modifier.height(22.dp)
                ) { Text("Hapus", color = PrimaryBlue, fontSize = 11.sp) }
            }
        }
    }
    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text("Hapus?") },
            text = { Text("Hapus pembelian ${tx.category} untuk ${tx.vehicle}?") },
            confirmButton = {
                TextButton(onClick = { onDelete(); showConfirm = false }) {
                    Text("Hapus", color = ExpenseRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) { Text("Batal", color = TextGray) }
            }
        )
    }
}

@Composable
fun MotorDialog(
    item: Transaction?,
    save: (Long, String, String, String, String) -> Unit,
    dismiss: () -> Unit
) {
    var amount by remember { mutableStateOf(if (item != null) formatInputRibuan(item.amount.toString()) else "") }
    var category by remember { mutableStateOf(item?.category ?: "Oli") }
    var note by remember { mutableStateOf(item?.note ?: "") }
    var date by remember { mutableStateOf(item?.date ?: LocalDate.now().toString()) }
    var vehicle by remember { mutableStateOf(item?.vehicle?.takeIf { it.isNotBlank() } ?: "PCX") }

    AlertDialog(
        onDismissRequest = dismiss,
        title = {
            Text(
                if (item == null) "Catat Sparepart" else "Edit Sparepart",
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("Pilih Motor", fontSize = 12.sp, color = TextGray, fontWeight = FontWeight.Bold)
                Row(
                    Modifier.fillMaxWidth().background(Color(0xFFF0F0F0), RoundedCornerShape(12.dp)).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    VEHICLES.forEach { v ->
                        val isSel = vehicle == v
                        Button(
                            onClick = { vehicle = v },
                            modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isSel) PrimaryBlue else Color.Transparent,
                                contentColor = if (isSel) Color.White else TextGray
                            ),
                            shape = RoundedCornerShape(8.dp), elevation = null
                        ) { Text("${VEHICLE_ICONS[v]} $v") }
                    }
                }

                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = formatInputRibuan(it) },
                    label = { Text("Nominal") },
                    prefix = { Text("Rp ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )

                Text("Kategori Sparepart", fontSize = 12.sp, color = TextGray, fontWeight = FontWeight.Bold)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SPAREPART_CATEGORIES.chunked(4).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            row.forEach { (name, icon) ->
                                val isSel = category == name
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.clickable { category = name }.padding(4.dp).width(66.dp)
                                ) {
                                    Box(
                                        Modifier.size(44.dp)
                                            .background(if (isSel) PrimaryBlue else Color(0xFFF5F5F5), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) { Text(icon, fontSize = 20.sp) }
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        name, fontSize = 9.sp,
                                        color = if (isSel) PrimaryBlue else TextGray,
                                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal,
                                        textAlign = TextAlign.Center, maxLines = 1
                                    )
                                }
                            }
                            if (row.size < 4) {
                                repeat(4 - row.size) { Spacer(Modifier.width(66.dp)) }
                            }
                        }
                    }
                }

                OutlinedTextField(
                    date, { date = it },
                    label = { Text("Tanggal") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
                OutlinedTextField(
                    note, { note = it },
                    label = { Text("Catatan (mis. Oli Shell 0.8L)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = amount.replace(".", "").toLongOrNull()
                    if (clean != null && clean > 0) save(clean, category, note, date, vehicle)
                },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp)
            ) { Text("Simpan", fontSize = 16.sp) }
        },
        dismissButton = {
            TextButton(onClick = dismiss, modifier = Modifier.fillMaxWidth()) {
                Text("Batal", color = TextGray)
            }
        }
    )
}

private fun sparepartIcon(cat: String): String = when (cat) {
    "Oli" -> "🛢️"
    "Ban" -> "⚫"
    "Servis Rutin" -> "🔧"
    "Servis Besar" -> "🛠️"
    "Aksesoris" -> "✨"
    "Sparepart Mesin" -> "⚙️"
    "Kelistrikan" -> "🔋"
    else -> "📦"
}

// ==================================================================
// ==== PENGATURAN ===================================================
// ==================================================================
@Composable
fun SettingsScreen(context: Context, vm: FinanceViewModel, currentMonth: YearMonth, onLanguageChange: (String) -> Unit) {
    var showLanguageDialog by remember { mutableStateOf(false) }
    val sharedPrefs = context.getSharedPreferences("Settings", Context.MODE_PRIVATE)
    val currentLang = sharedPrefs.getString("My_Lang", "in") ?: "in"
    val all by vm.transactions.collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()

    val backupOut = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    val arr = JSONArray()
                    all.forEach {
                        arr.put(
                            JSONObject()
                                .put("id", it.id)
                                .put("type", it.type)
                                .put("amount", it.amount)
                                .put("category", it.category)
                                .put("note", it.note)
                                .put("date", it.date)
                                .put("vehicle", it.vehicle)
                        )
                    }
                    context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(arr.toString(2)) }
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Backup berhasil", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Gagal backup: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }
    val backupIn = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch(Dispatchers.IO) {
                try {
                    val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: "[]"
                    val arr = JSONArray(text)
                    val items = mutableListOf<Transaction>()
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        items.add(
                            Transaction(
                                id = 0,
                                type = o.getString("type"),
                                amount = o.getLong("amount"),
                                category = o.getString("category"),
                                note = o.optString("note"),
                                date = o.getString("date"),
                                vehicle = o.optString("vehicle", "")
                            )
                        )
                    }
                    vm.replace(items)
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Restore berhasil: ${items.size} transaksi", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "Gagal restore: ${e.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().background(BackgroundGray).padding(16.dp).verticalScroll(rememberScrollState())) {
        Text(stringResource(id = R.string.settings), fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.Black, modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(modifier = Modifier.height(24.dp))
        Text(stringResource(id = R.string.general), fontSize = 12.sp, color = TextGray, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))
        Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
            Column {
                // Menu Bahasa
                Row(modifier = Modifier.fillMaxWidth().clickable { showLanguageDialog = true }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).background(Color(0xFF9C27B0), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Settings, contentDescription = null, tint = Color.White)
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(stringResource(id = R.string.language), fontWeight = FontWeight.Medium)
                        Text(if (currentLang == "in") "🇮🇩 ${stringResource(id = R.string.indonesian)}" else "🇬🇧 ${stringResource(id = R.string.english)}", fontSize = 12.sp, color = TextGray)
                    }
                    Icon(Icons.Default.KeyboardArrowRight, contentDescription = null, tint = TextGray)
                }

                HorizontalDivider(color = Color.LightGray.copy(alpha = 0.3f), modifier = Modifier.padding(horizontal = 16.dp))

                // Menu Ekspor PDF
                Row(modifier = Modifier.fillMaxWidth().clickable {
                    val monthlyTransactions = all.filter { it.date.startsWith(monthKey(currentMonth)) }
                    if (monthlyTransactions.isEmpty()) {
                        Toast.makeText(context, "Tidak ada transaksi di bulan ini", Toast.LENGTH_SHORT).show()
                    } else {
                        exportToPdf(context, currentMonth, monthlyTransactions)
                    }
                }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).background(Color(0xFF3F51B5), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Share, contentDescription = null, tint = Color.White)
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Ekspor Laporan PDF", fontWeight = FontWeight.Medium)
                        Text("Simpan laporan bulan ini ke PDF", fontSize = 12.sp, color = TextGray)
                    }
                }

                HorizontalDivider(color = Color.LightGray.copy(alpha = 0.3f), modifier = Modifier.padding(horizontal = 16.dp))

                // Menu Ekspor JSON
                Row(modifier = Modifier.fillMaxWidth().clickable { backupOut.launch("trxq-backup-${LocalDate.now()}.json") }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).background(Color(0xFF4CAF50), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = Color.White)
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Ekspor Data (Backup)", fontWeight = FontWeight.Medium)
                        Text("Simpan ke file JSON", fontSize = 12.sp, color = TextGray)
                    }
                }
                HorizontalDivider(color = Color.LightGray.copy(alpha = 0.3f), modifier = Modifier.padding(horizontal = 16.dp))

                // Menu Impor JSON
                Row(modifier = Modifier.fillMaxWidth().clickable { backupIn.launch(arrayOf("application/json", "text/*")) }.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(40.dp).background(Color(0xFFF44336), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = null, tint = Color.White)
                    }
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Impor Data (Restore)", fontWeight = FontWeight.Medium)
                        Text("Pulihkan dari file JSON", fontSize = 12.sp, color = TextGray)
                    }
                }
            }
        }
    }

    if (showLanguageDialog) {
        AlertDialog(
            onDismissRequest = { showLanguageDialog = false },
            title = { Text(stringResource(id = R.string.language), fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Row(modifier = Modifier.fillMaxWidth().clickable { onLanguageChange("in"); showLanguageDialog = false }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("🇮🇩 ${stringResource(id = R.string.indonesian)}", modifier = Modifier.weight(1f), fontSize = 16.sp)
                        if (currentLang == "in") Icon(Icons.Default.Check, contentDescription = null, tint = PrimaryBlue)
                    }
                    Row(modifier = Modifier.fillMaxWidth().clickable { onLanguageChange("en"); showLanguageDialog = false }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("🇬🇧 ${stringResource(id = R.string.english)}", modifier = Modifier.weight(1f), fontSize = 16.sp)
                        if (currentLang == "en") Icon(Icons.Default.Check, contentDescription = null, tint = PrimaryBlue)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showLanguageDialog = false }) { Text(stringResource(id = R.string.cancel), color = TextGray) } }
        )
    }
}

// ==================================================================
// ==== KOMPONEN UMUM ================================================
// ==================================================================
@Composable
fun MonthPicker(month: YearMonth, onChange: (YearMonth) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        IconButton(onClick = { onChange(month.minusMonths(1)) }) { Icon(Icons.Default.KeyboardArrowLeft, contentDescription = null) }
        Text(month.month.name.lowercase().replaceFirstChar { it.uppercase() } + " " + month.year, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        IconButton(onClick = { onChange(month.plusMonths(1)) }) { Icon(Icons.Default.KeyboardArrowRight, contentDescription = null) }
    }
}

@Composable
fun BarCompare(income: Long, expense: Long) {
    val max = maxOf(income, expense, 1L)
    Column {
        listOf(stringResource(id = R.string.income) to income, stringResource(id = R.string.expense) to expense).forEach { (label, v) ->
            Text("$label • Rp ${formatRibuan(v)}", fontSize = 12.sp, color = TextGray)
            Spacer(modifier = Modifier.height(4.dp))
            Box(Modifier.fillMaxWidth().height(12.dp).background(Color.LightGray.copy(alpha = 0.3f), RoundedCornerShape(6.dp))) {
                Box(Modifier.fillMaxWidth((v.toFloat() / max).coerceIn(0f, 1f)).fillMaxHeight().background(if (label == stringResource(id = R.string.income)) IncomeGreen else OrangeExpense, RoundedCornerShape(6.dp)))
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
fun TransactionItemCard(item: Transaction, onClick: () -> Unit, onDelete: () -> Unit) {
    var showDeleteConfirm by remember { mutableStateOf(false) }
    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White), modifier = Modifier.fillMaxWidth().clickable { onClick() }) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(CircleShape).background(BackgroundGray), contentAlignment = Alignment.Center) {
                Text(categoryIcon(item.category), fontSize = 24.sp)
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(item.note.ifBlank { item.category }, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("${item.date} • ${if (item.type == "Pemasukan") stringResource(id = R.string.income) else stringResource(id = R.string.expense)}", color = TextGray, fontSize = 12.sp)
                if (item.vehicle.isNotBlank()) {
                    Text("${VEHICLE_ICONS[item.vehicle] ?: "🏍️"} ${item.vehicle}", fontSize = 11.sp, color = PrimaryBlue)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text((if (item.type == "Pemasukan") "+" else "-") + "Rp " + formatRibuan(item.amount), color = if (item.type == "Pemasukan") IncomeGreen else ExpenseRed, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                TextButton(onClick = { showDeleteConfirm = true }, contentPadding = PaddingValues(0.dp), modifier = Modifier.height(24.dp)) {
                    Text(stringResource(id = R.string.delete), color = PrimaryBlue, fontSize = 12.sp)
                }
            }
        }
    }
    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Hapus Transaksi?") },
            text = { Text("Yakin ingin menghapus transaksi ini?") },
            confirmButton = {
                TextButton(onClick = { onDelete(); showDeleteConfirm = false }) {
                    Text("Hapus", color = ExpenseRed, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(stringResource(id = R.string.cancel), color = TextGray) }
            }
        )
    }
}

@Composable
fun MonthlyChart(all: List<Transaction>, selectedMonth: YearMonth) {
    val months = (5 downTo 0).map { selectedMonth.minusMonths(it.toLong()) }
    val values = months.map { m ->
        val rows = all.filter { it.date.startsWith(m.toString()) }
        rows.filter { it.type == "Pemasukan" }.sumOf { it.amount } to rows.filter { it.type == "Pengeluaran" }.sumOf { it.amount }
    }
    val maxValue = (values.flatMap { pair -> listOf(pair.first, pair.second) }.maxOrNull() ?: 0L).coerceAtLeast(1L)
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(IncomeGreen, CircleShape))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(id = R.string.income), fontSize = 12.sp, color = TextGray)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).background(Color(0xFFE65B78), CircleShape))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(id = R.string.expense), fontSize = 12.sp, color = TextGray)
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(modifier = Modifier.fillMaxWidth().height(130.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.Bottom) {
                months.forEachIndexed { index, m ->
                    val (inc, exp) = values[index]
                    Column(modifier = Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Bottom) {
                        Row(modifier = Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.Bottom) {
                            Box(Modifier.width(12.dp).fillMaxHeight(if (inc == 0L) 0f else (inc.toFloat() / maxValue).coerceIn(0.02f, 1f)).background(IncomeGreen, RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)))
                            Spacer(Modifier.width(4.dp))
                            Box(Modifier.width(12.dp).fillMaxHeight(if (exp == 0L) 0f else (exp.toFloat() / maxValue).coerceIn(0.02f, 1f)).background(Color(0xFFE65B78), RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp)))
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        val monthName = m.month.name.take(3).lowercase()
                        Text(monthName.replaceFirstChar { char -> char.uppercase() }, fontSize = 10.sp, color = TextGray)
                    }
                }
            }
        }
    }
}

@Composable
fun TransactionDialog(
    item: Transaction?,
    save: (String, Long, String, String, String, String) -> Unit,
    dismiss: () -> Unit
) {
    var type by remember { mutableStateOf(item?.type ?: "Pengeluaran") }
    var amount by remember { mutableStateOf(if (item != null) formatInputRibuan(item.amount.toString()) else "") }
    var category by remember { mutableStateOf(item?.category ?: "Makanan") }
    var note by remember { mutableStateOf(item?.note ?: "") }
    var date by remember { mutableStateOf(item?.date ?: LocalDate.now().toString()) }
    var vehicle by remember { mutableStateOf(item?.vehicle ?: "") }

    val catList = if (type == "Pemasukan") {
        listOf("Gaji" to "💼", "Bonus" to "🎁", "Usaha" to "🏪", "Lainnya" to "💰")
    } else {
        listOf(
            "Makanan" to "🍔", "Rumah tangga" to "🏠", "Transportasi" to "🚗",
            "Tagihan" to "🧾", "Belanja" to "🛍️", "Kesehatan" to "💊",
            "Pendidikan" to "📚", "Lainnya" to "💰"
        )
    }

    AlertDialog(
        onDismissRequest = dismiss,
        title = {
            Text(
                if (item == null) stringResource(id = R.string.add_transaction) else stringResource(id = R.string.edit_transaction),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(
                    Modifier.fillMaxWidth().background(Color(0xFFF0F0F0), RoundedCornerShape(12.dp)).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Button(
                        onClick = { type = "Pengeluaran"; category = "Makanan" },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (type == "Pengeluaran") PrimaryBlue else Color.Transparent,
                            contentColor = if (type == "Pengeluaran") Color.White else TextGray
                        ),
                        shape = RoundedCornerShape(8.dp), elevation = null
                    ) { Text(stringResource(id = R.string.expense)) }

                    Button(
                        onClick = { type = "Pemasukan"; category = "Gaji" },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (type == "Pemasukan") PrimaryBlue else Color.Transparent,
                            contentColor = if (type == "Pemasukan") Color.White else TextGray
                        ),
                        shape = RoundedCornerShape(8.dp), elevation = null
                    ) { Text(stringResource(id = R.string.income)) }
                }

                OutlinedTextField(
                    value = amount,
                    onValueChange = { amount = formatInputRibuan(it) },
                    label = { Text(stringResource(id = R.string.amount)) },
                    prefix = { Text("Rp ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)
                )

                Text(stringResource(id = R.string.category), fontSize = 12.sp, color = TextGray, fontWeight = FontWeight.Bold)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    catList.chunked(4).forEach { rowItems ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                            rowItems.forEach { (catName, icon) ->
                                val isSelected = category == catName
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.clickable { category = catName }.padding(4.dp).width(60.dp)
                                ) {
                                    Box(
                                        modifier = Modifier.size(48.dp).background(if (isSelected) PrimaryBlue else Color(0xFFF5F5F5), CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) { Text(icon, fontSize = 24.sp) }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        catName, fontSize = 10.sp,
                                        color = if (isSelected) PrimaryBlue else TextGray,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                        textAlign = TextAlign.Center, maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                // Pilih motor (opsional)
                Text("Kendaraan (opsional)", fontSize = 12.sp, color = TextGray, fontWeight = FontWeight.Bold)
                Row(
                    Modifier.fillMaxWidth().background(Color(0xFFF0F0F0), RoundedCornerShape(12.dp)).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    val opts = listOf("" to "Umum") + VEHICLES.map { it to "${VEHICLE_ICONS[it]} $it" }
                    opts.forEach { (v, label) ->
                        val isSel = vehicle == v
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(8.dp))
                                .background(if (isSel) PrimaryBlue else Color.Transparent)
                                .clickable { vehicle = v }
                                .padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(label, fontSize = 12.sp, color = if (isSel) Color.White else TextGray, fontWeight = if (isSel) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }

                OutlinedTextField(date, { date = it }, label = { Text(stringResource(id = R.string.date)) }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
                OutlinedTextField(note, { note = it }, label = { Text(stringResource(id = R.string.note)) }, singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanAmount = amount.replace(".", "").toLongOrNull()
                    if (cleanAmount != null && cleanAmount > 0) {
                        save(type, cleanAmount, category, note, date, vehicle)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue),
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)
            ) { Text(stringResource(id = R.string.save), fontSize = 16.sp) }
        },
        dismissButton = {
            TextButton(onClick = dismiss, modifier = Modifier.fillMaxWidth()) { Text(stringResource(id = R.string.cancel), color = TextGray) }
        }
    )
}

private fun categoryIcon(category: String): String = when (category.lowercase()) {
    "makanan", "makan", "makanan & minuman" -> "🍔"
    "rumah tangga", "rumah" -> "🏠"
    "transportasi" -> "🚗"
    "tagihan", "tagihan listrik" -> "🧾"
    "belanja" -> "🛍️"
    "kesehatan" -> "💊"
    "pendidikan" -> "📚"
    "gaji", "gaji bulanan" -> "💼"
    "bonus" -> "🎁"
    "usaha" -> "🏪"
    else -> "💰"
}

// ==================================================================
// ==== PDF EXPORT (MediaStore + multi-page) ========================
// ==================================================================
fun exportToPdf(context: Context, month: YearMonth, transactions: List<Transaction>) {
    val pdfDocument = PdfDocument()
    val paint = Paint()
    val linePaint = Paint().apply { color = AndroidColor.LTGRAY; strokeWidth = 1f }

    var pageNumber = 1
    var pageInfo = PdfDocument.PageInfo.Builder(595, 842, pageNumber).create()
    var page = pdfDocument.startPage(pageInfo)
    var canvas: Canvas = page.canvas

    var yPosition = 50f
    paint.color = AndroidColor.BLACK
    paint.textSize = 18f
    paint.isFakeBoldText = true
    canvas.drawText("Laporan Keuangan TRXQ", 40f, yPosition, paint)
    yPosition += 20f

    paint.textSize = 12f
    paint.isFakeBoldText = false
    val monthName = month.month.name.lowercase().replaceFirstChar { it.uppercase() }
    canvas.drawText("Periode: $monthName ${month.year}", 40f, yPosition, paint)
    yPosition += 15f
    canvas.drawLine(40f, yPosition, 555f, yPosition, linePaint)
    yPosition += 25f

    paint.isFakeBoldText = true
    canvas.drawText("Tanggal", 40f, yPosition, paint)
    canvas.drawText("Kategori / Catatan", 150f, yPosition, paint)
    canvas.drawText("Tipe", 350f, yPosition, paint)
    canvas.drawText("Nominal", 450f, yPosition, paint)
    yPosition += 10f
    canvas.drawLine(40f, yPosition, 555f, yPosition, linePaint)
    yPosition += 20f

    paint.isFakeBoldText = false
    var totalIncome = 0L
    var totalExpense = 0L

    fun newPageIfNeeded() {
        if (yPosition > 780f) {
            pdfDocument.finishPage(page)
            pageNumber++
            pageInfo = PdfDocument.PageInfo.Builder(595, 842, pageNumber).create()
            page = pdfDocument.startPage(pageInfo)
            canvas = page.canvas
            yPosition = 50f
            paint.isFakeBoldText = true
            canvas.drawText("Laporan Keuangan TRXQ (lanjutan)", 40f, yPosition, paint)
            yPosition += 20f
            paint.isFakeBoldText = false
        }
    }

    transactions.sortedBy { it.date }.forEach { tx ->
        newPageIfNeeded()
        val note = tx.note.ifBlank { tx.category }
        canvas.drawText(tx.date, 40f, yPosition, paint)
        val label = if (tx.vehicle.isNotBlank()) "[${tx.vehicle}] $note" else note
        canvas.drawText(label.take(25) + if (label.length > 25) "..." else "", 150f, yPosition, paint)
        canvas.drawText(if (tx.type == "Pemasukan") "Masuk" else "Keluar", 350f, yPosition, paint)
        val nominalStr = if (tx.type == "Pemasukan") "+ ${formatRibuan(tx.amount)}" else "- ${formatRibuan(tx.amount)}"
        canvas.drawText(nominalStr, 450f, yPosition, paint)
        if (tx.type == "Pemasukan") totalIncome += tx.amount else totalExpense += tx.amount
        yPosition += 20f
    }

    newPageIfNeeded()
    yPosition += 10f
    canvas.drawLine(40f, yPosition, 555f, yPosition, linePaint)
    yPosition += 25f
    paint.isFakeBoldText = true
    canvas.drawText("Total Pemasukan: Rp ${formatRibuan(totalIncome)}", 350f, yPosition, paint)
    yPosition += 20f
    canvas.drawText("Total Pengeluaran: Rp ${formatRibuan(totalExpense)}", 350f, yPosition, paint)
    yPosition += 20f
    canvas.drawText("Sisa Saldo: Rp ${formatRibuan(totalIncome - totalExpense)}", 350f, yPosition, paint)

    pdfDocument.finishPage(page)

    val fileName = "TRXQ_${monthName}_${month.year}.pdf"

    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Gagal membuat file di MediaStore")
            resolver.openOutputStream(uri)?.use { pdfDocument.writeTo(it) }
            Toast.makeText(context, "PDF tersimpan di Downloads/$fileName", Toast.LENGTH_LONG).show()
        } else {
            @Suppress("DEPRECATION")
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, fileName)
            FileOutputStream(file).use { pdfDocument.writeTo(it) }
            Toast.makeText(context, "PDF tersimpan di Downloads/$fileName", Toast.LENGTH_LONG).show()
        }
    } catch (e: Exception) {
        Toast.makeText(context, "Gagal menyimpan PDF: ${e.message}", Toast.LENGTH_LONG).show()
    } finally {
        pdfDocument.close()
    }
}
