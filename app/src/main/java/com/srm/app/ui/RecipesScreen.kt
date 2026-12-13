package com.srm.app.ui


import com.srm.app.S
import com.srm.app.R
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import com.srm.app.AppViewModel
import com.srm.app.data.Recipe

private enum class Filter(val label: String) { ALL(S(R.string.s338)), FAV(S(R.string.s339)), RECENT(S(R.string.s340)) }

@Composable
fun RecipesScreen(vm: AppViewModel) {
    val recipes by vm.recipes.collectAsState()
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(Filter.ALL) }
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Recipe?>(null) }
    var deleting by remember { mutableStateOf<Recipe?>(null) }

    val shown = recipes.filter { it.name.contains(query, ignoreCase = true) || it.formula.contains(query, ignoreCase = true) }.let { l ->
        when (filter) {
            Filter.ALL -> l
            Filter.FAV -> l.filter { it.favorite }
            Filter.RECENT -> l.filter { it.lastUsed > 0 }.sortedByDescending { it.lastUsed }.take(6)
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ScreenTitle(S(R.string.s182))
        OutlinedTextField(
            value = query, onValueChange = { query = it }, singleLine = true,
            placeholder = { Text(S(R.string.s341), color = SrmColors.Muted) },
            modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Filter.entries.forEach { f ->
                val on = f == filter
                Box(
                    Modifier.height(36.dp).clip(RoundedCornerShape(999.dp))
                        .background(if (on) SrmColors.Accent else SrmColors.Text.copy(alpha = 0.09f))
                        .clickable { filter = f }.padding(horizontal = 16.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(f.label, color = if (on) SrmColors.Ink else SrmColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Bold) }
            }
        }
        LazyVerticalGrid(
            columns = GridCells.Fixed(2), modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(shown, key = { it.id }) { r -> RecipeTile(
                r, canDelete = recipes.size > 1, onOpen = { vm.select(r.id) }, onFav = { vm.toggleFavorite(r.id) },
                onEdit = { editing = r }, onDelete = { deleting = r },
            ) }
            item(key = "new") {
                Column(
                    Modifier.fillMaxWidth().height(170.dp).clip(RoundedCornerShape(18.dp))
                        .background(SrmColors.Text.copy(alpha = 0.04f)).clickable { creating = true },
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, tint = SrmColors.Muted)
                    Text(S(R.string.s342), color = SrmColors.Muted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
    if (creating) RecipeDialog(null, onDismiss = { creating = false }) { n, a, b, c, m -> vm.addRecipe(n, a, b, c, m); creating = false }
    editing?.let { r ->
        RecipeDialog(r, onDismiss = { editing = null }) { n, a, b, c, m -> vm.updateRecipe(r.id, n, a, b, c, m); editing = null }
    }
    deleting?.let { r ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(S(R.string.s343)) },
            text = { Text(S(R.string.s344, r.name)) },
            confirmButton = { TextButton(onClick = { vm.deleteRecipe(r.id); deleting = null }) { Text(S(R.string.s345), color = SrmColors.Danger) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(S(R.string.s148)) } },
        )
    }
}

@Composable
private fun RecipeTile(r: Recipe, canDelete: Boolean, onOpen: () -> Unit, onFav: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    val comps = listOf(
        Color(0xFF5AA9FF) to r.a, Color(0xFF4FD1B5) to r.b, Color(0xFFFFA95C) to r.c, Color(0xFFE9E2D0) to r.base,
    )
    Column(Modifier.clip(RoundedCornerShape(18.dp)).background(SrmColors.Card).clickable(onClick = onOpen)) {
        Box(Modifier.fillMaxWidth().height(112.dp).background(Brush.verticalGradient(listOf(Color(0xFF2F3645), Color(0xFF1B202B))))) {
            StaticMolecule(moleculeIndexFor(r), 100.dp, Modifier.align(Alignment.Center))
            Text(chem(r.formula), color = Color.White.copy(alpha = 0.9f), fontSize = 11.sp, fontWeight = FontWeight.Bold,
                letterSpacing = 0.3.sp, modifier = Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 7.dp))
            Box(Modifier.align(Alignment.TopStart)) {
                IconButton(onClick = { menu = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = S(R.string.s346), tint = Color.White.copy(alpha = 0.85f))
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text(S(R.string.s347)) }, onClick = { menu = false; onEdit() })
                    if (canDelete) DropdownMenuItem(text = { Text(S(R.string.s345), color = SrmColors.Danger) }, onClick = { menu = false; onDelete() })
                }
            }
            IconButton(onClick = onFav, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(if (r.favorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, contentDescription = S(R.string.s348), tint = Color.White.copy(alpha = 0.85f))
            }
        }
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(r.name, color = SrmColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(SrmColors.Text.copy(alpha = 0.12f))) {
                comps.filter { it.second > 0f }.forEach { (c, v) -> Box(Modifier.weight(v).fillMaxHeight().background(c)) }
            }
            Text(S(R.string.s349, r.componentCount), color = SrmColors.Muted, fontSize = 12.sp)
        }
    }
}

@Composable
private fun RecipeDialog(initial: Recipe?, onDismiss: () -> Unit, onCreate: (String, Float, Float, Float, Int) -> Unit) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var mol by remember { mutableStateOf(initial?.let { moleculeIndexFor(it) } ?: 0) }
    var a by remember { mutableStateOf(initial?.let { fmt1(it.a) } ?: "") }
    var b by remember { mutableStateOf(initial?.let { fmt1(it.b) } ?: "") }
    var c by remember { mutableStateOf(initial?.let { fmt1(it.c) } ?: "") }
    var base by remember { mutableStateOf(initial?.let { fmt1(it.base) } ?: "") }
    fun num(s: String) = s.replace(',', '.').toFloatOrNull() ?: 0f
    val liquids = num(a) + num(b) + num(c)
    // пустое поле основы = остаток до 100 г
    val baseG = if (base.isBlank()) 100f - liquids else num(base)
    val total = liquids + baseG
    val valid = name.isNotBlank() && baseG >= 0f && kotlin.math.abs(total - 100f) < 0.05f &&
        listOf(a, b, c).all { num(it) >= 0f }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) S(R.string.s342) else S(R.string.s350)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text(S(R.string.s351)) }, singleLine = true)
                MoleculePicker(mol) { mol = it }
                val kb = KeyboardOptions(keyboardType = KeyboardType.Decimal)
                OutlinedTextField(a, { a = it }, label = { Text(S(R.string.s352)) }, singleLine = true, keyboardOptions = kb)
                OutlinedTextField(b, { b = it }, label = { Text(S(R.string.s353)) }, singleLine = true, keyboardOptions = kb)
                OutlinedTextField(c, { c = it }, label = { Text(S(R.string.s354)) }, singleLine = true, keyboardOptions = kb)
                OutlinedTextField(
                    base, { base = it }, label = { Text(S(R.string.s355)) }, singleLine = true, keyboardOptions = kb,
                    placeholder = { Text(fmt1((100f - liquids).coerceAtLeast(0f)), color = SrmColors.Muted) },
                    supportingText = { Text(S(R.string.s356), fontSize = 11.sp) },
                )
                Text(
                    S(R.string.s357, fmtG(total)) + if (valid || name.isBlank()) "" else S(R.string.s358),
                    color = if (kotlin.math.abs(total - 100f) < 0.05f) SrmColors.Ok else SrmColors.Danger, fontSize = 13.sp,
                )
            }
        },
        confirmButton = { TextButton(onClick = { onCreate(name.trim(), num(a), num(b), num(c), mol) }, enabled = valid) { Text(if (initial == null) S(R.string.s359) else S(R.string.s360)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(S(R.string.s148)) } },
    )
}

/** Выбор картинки молекулы для рецепта: ряд миниатюр, выбранная с рамкой. */
@Composable
private fun MoleculePicker(selected: Int, onSelect: (Int) -> Unit) {
    Text(S(R.string.s361, moleculeName(selected)), color = SrmColors.Muted, fontSize = 12.sp)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (i in 0 until MOLECULE_COUNT) {
            val shape = RoundedCornerShape(14.dp)
            Box(
                Modifier.size(62.dp).clip(shape)
                    .background(Brush.verticalGradient(listOf(Color(0xFF2F3645), Color(0xFF1B202B))))
                    .border(2.dp, if (i == selected) SrmColors.Accent else Color.Transparent, shape)
                    .clickable { onSelect(i) },
                contentAlignment = Alignment.Center,
            ) { StaticMolecule(i, 52.dp) }
        }
    }
}
