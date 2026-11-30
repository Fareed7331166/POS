package com.aurapos.ui.menu

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.aurapos.AppContainer
import com.aurapos.LocalAppContainer
import com.aurapos.data.SampleData
import com.aurapos.export.ExcelExports
import com.aurapos.model.Category
import com.aurapos.model.InventoryItem
import com.aurapos.model.MediaFile
import com.aurapos.model.Product
import com.aurapos.model.RecipeLine
import com.aurapos.model.SizeOption
import com.aurapos.ui.components.BaseViewModel
import com.aurapos.ui.components.CategoryIcons
import com.aurapos.ui.components.CellText
import com.aurapos.ui.components.Col
import com.aurapos.ui.components.CollectMessages
import com.aurapos.ui.components.ConfirmDialog
import com.aurapos.ui.components.DataTable
import com.aurapos.ui.components.EmptyState
import com.aurapos.ui.components.ExportButton
import com.aurapos.ui.components.FormDialog
import com.aurapos.ui.components.PillGroup
import com.aurapos.ui.components.PosCard
import com.aurapos.ui.components.PosTextField
import com.aurapos.ui.components.PrimaryButton
import com.aurapos.ui.components.ProductImage
import com.aurapos.ui.components.ScreenHeader
import com.aurapos.ui.theme.PosColors
import com.aurapos.platform.rememberImagePicker
import com.aurapos.util.money
import com.aurapos.util.newId
import com.aurapos.util.nowMillis
import com.aurapos.util.parseMoney
import com.aurapos.util.plainMajor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class MenuState(
    val categories: List<Category> = emptyList(),
    val products: List<Product> = emptyList(),
    val inventory: List<InventoryItem> = emptyList(),
    val categoryFilter: String? = null,
    val loaded: Boolean = false,
) {
    val visibleProducts: List<Product> get() = products.filter { categoryFilter == null || it.categoryId == categoryFilter }
}

class MenuViewModel(private val c: AppContainer) : BaseViewModel() {
    private val _state = MutableStateFlow(MenuState())
    val state: StateFlow<MenuState> = _state.asStateFlow()

    init {
        c.menu.categories().collectInto { l -> _state.update { it.copy(categories = l, loaded = true) } }
        c.menu.products().collectInto { l -> _state.update { it.copy(products = l, loaded = true) } }
        c.inventory.items().collectInto { l -> _state.update { it.copy(inventory = l) } }
    }

    fun filter(categoryId: String?) = _state.update { it.copy(categoryFilter = categoryId) }

    fun saveCategory(cat: Category) {
        if (cat.name.isBlank()) { toast("Enter a category name."); return }
        c.menu.saveCategory(cat.copy(name = cat.name.trim(), sortOrder = if (cat.id.isBlank()) state.value.categories.size + 1 else cat.sortOrder))
        toast("Category saved")
    }

    fun deleteCategory(cat: Category) {
        if (state.value.products.any { it.categoryId == cat.id }) { toast("Move or delete this category's products first."); return }
        c.menu.deleteCategory(cat.id); toast("${cat.name} deleted")
    }

    fun saveProduct(p: Product) {
        when {
            p.name.isBlank() -> toast("Enter a product name.")
            p.categoryId.isBlank() -> toast("Choose a category.")
            p.price <= 0 -> toast("Enter a price above zero.")
            else -> { c.menu.saveProduct(p.copy(name = p.name.trim())); toast("${p.name} saved") }
        }
    }

    fun deleteProduct(p: Product) {
        c.menu.deleteProduct(p.id)
        if (p.imagePath.isNotBlank()) launchSafe { c.cloud.delete(p.imagePath); c.media.remove(p.imagePath) }
        toast("${p.name} deleted")
    }

    var uploading by mutableStateOf(false)
        private set

    /** Uploads a product photo to Firebase Storage; [onDone] receives the download URL and storage path. */
    fun uploadPhoto(productId: String, productName: String, bytes: ByteArray, previousPath: String, onDone: (url: String, path: String) -> Unit) {
        if (bytes.size > 3 * 1024 * 1024) { toast("Choose a photo under 3 MB."); return }
        uploading = true
        launchSafe {
            try {
                val path = "products/$productId-${nowMillis()}.jpg"
                val url = c.cloud.upload(path, bytes, "image/jpeg")
                c.media.record(
                    MediaFile(
                        path = path, url = url, contentType = "image/jpeg", sizeBytes = bytes.size.toLong(), kind = "product",
                        productId = productId, productName = productName, uploadedAt = nowMillis(), uploadedBy = c.userEmail,
                    ),
                )
                onDone(url, path)
                if (previousPath.isNotBlank() && previousPath != path) {
                    runCatching { c.cloud.delete(previousPath) }
                    c.media.remove(previousPath)
                }
                toast("Photo uploaded")
            } finally {
                uploading = false
            }
        }
    }

    fun deletePhoto(path: String) { if (path.isNotBlank()) launchSafe { c.cloud.delete(path); c.media.remove(path) } }

    fun toggleAvailable(p: Product) = c.menu.saveProduct(p.copy(available = !p.available))

    fun loadSample() = launchSafe {
        if (!c.menu.isEmpty()) { toast("Your menu already has products, so the sample wasn't loaded."); return@launchSafe }
        // Sample items keep fixed ids so product recipes link to them.
        SampleData.inventory.forEach { c.inventory.seed(it) }
        SampleData.categories.forEach { c.menu.saveCategory(it) }
        SampleData.products.forEach { c.menu.saveProduct(it) }
        SampleData.stations.forEach { c.kitchen.saveStation(it) }
        toast("Sample menu loaded with Bar, Kitchen and Bakery stations")
    }

    fun export() = launchSafe {
        val s = state.value
        if (s.products.isEmpty()) { toast("No products to export."); return@launchSafe }
        val name = ExcelExports.fileName("menu")
        toast(c.export(name, ExcelExports.menu(s.categories, s.products, s.inventory)))
    }
}

@Composable
fun MenuScreen() {
    val c = LocalAppContainer.current
    val vm = viewModel { MenuViewModel(c) }
    val s by vm.state.collectAsState()
    CollectMessages(vm.messages)
    var editingCategory by remember { mutableStateOf<Category?>(null) }
    var editingProduct by remember { mutableStateOf<Product?>(null) }
    var deletingProduct by remember { mutableStateOf<Product?>(null) }
    var deletingCategory by remember { mutableStateOf<Category?>(null) }

    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ScreenHeader("Menu", "${s.categories.size} categories  |  ${s.products.size} products") {
            if (s.loaded && s.products.isEmpty()) OutlinedButton(onClick = vm::loadSample) { Text("Load sample menu") }
            ExportButton(vm::export)
            PrimaryButton("Add product", { editingProduct = Product(id = newId(), categoryId = s.categoryFilter ?: s.categories.firstOrNull()?.id ?: "") }, color = PosColors.Green)
        }
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val wide = maxWidth >= 900.dp
            val categoriesPanel: @Composable (Modifier) -> Unit = { m ->
                PosCard(m) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Categories", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        TextButton(onClick = { editingCategory = Category() }) { Text("Add", color = PosColors.Orange) }
                    }
                    HorizontalDivider(color = PosColors.Border)
                    LazyColumn {
                        item { CategoryRow("All products", null, s.categoryFilter == null, s.products.size, { vm.filter(null) }, null) }
                        items(s.categories, key = { it.id }) { cat ->
                            CategoryRow(cat.name, cat.icon, s.categoryFilter == cat.id, s.products.count { it.categoryId == cat.id }, { vm.filter(cat.id) }, { editingCategory = cat })
                        }
                    }
                }
            }
            val productsPanel: @Composable (Modifier) -> Unit = { m ->
                PosCard(m) {
                    val catName = s.categories.associate { it.id to it.name }
                    val invIds = s.inventory.map { it.id }.toSet()
                    DataTable(
                        rows = s.visibleProducts, key = { it.id }, modifier = Modifier.fillMaxSize(), onRowClick = { editingProduct = it },
                        empty = {
                            EmptyState("No products yet", "Add your first product, or load the sample menu to explore the app.") {
                                OutlinedButton(onClick = vm::loadSample) { Text("Load sample menu") }
                            }
                        },
                        columns = listOf(
                            Col("Product", 2f) { p ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    ProductImage(p.imageUrl, p.name, Modifier.size(40.dp))
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        CellText(p.name, bold = true)
                                        Text(p.subCategory.ifBlank { catName[p.categoryId] ?: "" }, style = MaterialTheme.typography.bodySmall, color = PosColors.Muted)
                                    }
                                }
                            },
                            Col("Category", 1f) { CellText(catName[it.categoryId] ?: "-", muted = true) },
                            Col("Price", 0.9f, Alignment.End) { CellText(it.price.money(), bold = true) },
                            Col("Recipe", 0.9f) { p ->
                                val n = p.recipe.count { it.inventoryItemId in invIds }
                                CellText(if (n == 0) "Not tracked" else "$n ingredients", muted = n == 0)
                            },
                            Col("On sale", 0.8f, Alignment.End) { p -> Switch(checked = p.available, onCheckedChange = { vm.toggleAvailable(p) }) },
                        ),
                    )
                }
            }
            if (wide) Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                categoriesPanel(Modifier.width(280.dp).fillMaxHeight())
                productsPanel(Modifier.weight(1f).fillMaxHeight())
            } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                categoriesPanel(Modifier.fillMaxWidth().height(220.dp))
                productsPanel(Modifier.fillMaxWidth().weight(1f))
            }
        }
    }

    editingCategory?.let { cat ->
        CategoryDialog(
            cat, onSave = { vm.saveCategory(it); editingCategory = null },
            onDelete = if (cat.id.isNotBlank()) ({ deletingCategory = cat }) else null,
            onDismiss = { editingCategory = null },
        )
    }
    editingProduct?.let { p ->
        ProductDialog(
            p, s.categories, s.inventory, vm,
            onSave = { vm.saveProduct(it); if (it.name.isNotBlank() && it.categoryId.isNotBlank() && it.price > 0) editingProduct = null },
            isNew = s.products.none { it.id == p.id },
            onDelete = if (s.products.any { it.id == p.id }) ({ deletingProduct = p }) else null,
            onDismiss = { editingProduct = null },
        )
    }
    deletingProduct?.let { p ->
        ConfirmDialog("Delete ${p.name}?", "It disappears from the menu. Past orders keep their item names.", "Delete product",
            onConfirm = { vm.deleteProduct(p); editingProduct = null }, onDismiss = { deletingProduct = null })
    }
    deletingCategory?.let { cat ->
        ConfirmDialog("Delete ${cat.name}?", "Only empty categories can be deleted.", "Delete category",
            onConfirm = { vm.deleteCategory(cat); editingCategory = null }, onDismiss = { deletingCategory = null })
    }
}

@Composable
private fun CategoryRow(name: String, icon: String?, selected: Boolean, count: Int, onClick: () -> Unit, onEdit: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(CategoryIcons.of(icon), null, tint = if (selected) PosColors.Green else PosColors.Muted, modifier = Modifier.size(20.dp))
        if (icon != null) Spacer(Modifier.width(10.dp))
        Text(name, Modifier.weight(1f), color = if (selected) PosColors.Green else PosColors.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("$count", color = PosColors.Muted, style = MaterialTheme.typography.bodySmall)
        if (onEdit != null) TextButton(onClick = onEdit) { Text("Edit") }
    }
}

@Composable
private fun CategoryDialog(initial: Category, onSave: (Category) -> Unit, onDelete: (() -> Unit)?, onDismiss: () -> Unit) {
    var name by remember { mutableStateOf(initial.name) }
    var icon by remember { mutableStateOf(initial.icon) }
    var subs by remember { mutableStateOf(initial.subCategories.joinToString(", ")) }
    FormDialog(
        title = if (initial.id.isBlank()) "Add category" else "Edit category",
        onDismiss = onDismiss, confirmText = "Save category",
        onConfirm = { onSave(initial.copy(name = name, icon = icon, subCategories = subs.split(",").map { it.trim() }.filter { it.isNotBlank() })) },
        confirmEnabled = name.isNotBlank(),
        extraAction = onDelete?.let { { TextButton(onClick = it) { Text("Delete", color = PosColors.Danger) } } },
    ) {
        PosTextField(name, { name = it }, "Category name", Modifier.fillMaxWidth())
        Text("Icon", style = MaterialTheme.typography.labelMedium, color = PosColors.Muted)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CategoryIcons.all.forEach { (key, vector) ->
                IconButton(onClick = { icon = key }) {
                    Icon(vector, contentDescription = key, tint = if (icon == key) PosColors.Green else PosColors.Muted)
                }
            }
        }
        PosTextField(subs, { subs = it }, "Filters shown above the menu", Modifier.fillMaxWidth(), supportingText = "Separate with commas, e.g. Ice Coffee, Americano")
    }
}

@Composable
private fun ProductDialog(
    initial: Product,
    categories: List<Category>,
    inventory: List<InventoryItem>,
    vm: MenuViewModel,
    isNew: Boolean,
    onSave: (Product) -> Unit,
    onDelete: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var name by remember { mutableStateOf(initial.name) }
    var categoryId by remember { mutableStateOf(initial.categoryId) }
    var sub by remember { mutableStateOf(initial.subCategory) }
    var price by remember { mutableStateOf(if (initial.price > 0) initial.price.plainMajor() else "") }
    var imageUrl by remember { mutableStateOf(initial.imageUrl) }
    var imagePath by remember { mutableStateOf(initial.imagePath) }
    val pickPhoto = rememberImagePicker { bytes ->
        if (bytes != null) vm.uploadPhoto(initial.id, name, bytes, imagePath) { url, path -> imageUrl = url; imagePath = path }
    }
    var available by remember { mutableStateOf(initial.available) }
    var sizes by remember { mutableStateOf(initial.sizes.joinToString(", ") { "${it.name}=${it.priceDelta.plainMajor()}" }) }
    val recipe = remember { mutableStateListOf<RecipeLine>().apply { addAll(initial.recipe) } }
    val category = categories.firstOrNull { it.id == categoryId }

    FormDialog(
        title = if (isNew) "Add product" else "Edit product",
        onDismiss = onDismiss, confirmText = "Save product",
        onConfirm = {
            onSave(
                initial.copy(
                    name = name, categoryId = categoryId, subCategory = sub, price = parseMoney(price) ?: 0,
                    imageUrl = imageUrl.trim(), imagePath = imagePath, available = available, sizes = parseSizes(sizes),
                    recipe = recipe.filter { it.inventoryItemId.isNotBlank() && it.quantity > 0 },
                ),
            )
        },
        extraAction = onDelete?.let { { TextButton(onClick = it) { Text("Delete", color = PosColors.Danger) } } },
    ) {
        PosTextField(name, { name = it }, "Product name", Modifier.fillMaxWidth())
        Text("Category", style = MaterialTheme.typography.labelMedium, color = PosColors.Muted)
        if (categories.isEmpty()) Text("Add a category first.", color = PosColors.Danger)
        PillGroup(categories, category ?: categories.firstOrNull(), { it?.name ?: "" }, { categoryId = it?.id ?: ""; sub = "" })
        if (!category?.subCategories.isNullOrEmpty()) {
            Text("Filter", style = MaterialTheme.typography.labelMedium, color = PosColors.Muted)
            PillGroup(listOf("") + category!!.subCategories, sub, { it.ifBlank { "None" } }, { sub = it })
        }
        PosTextField(price, { price = it }, "Price", Modifier.fillMaxWidth(), KeyboardType.Decimal)
        PosTextField(sizes, { sizes = it }, "Sizes (optional)", Modifier.fillMaxWidth(), supportingText = "Name=extra price, e.g. Regular=0, Large=150")
        Text("Photo", style = MaterialTheme.typography.labelMedium, color = PosColors.Muted)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ProductImage(imageUrl, name.ifBlank { "?" }, Modifier.size(72.dp))
            Column {
                OutlinedButton(onClick = pickPhoto, enabled = !vm.uploading) {
                    Text(if (vm.uploading) "Uploading..." else if (imageUrl.isBlank()) "Upload photo" else "Change photo")
                }
                if (imageUrl.isNotBlank()) TextButton(onClick = { vm.deletePhoto(imagePath); imageUrl = ""; imagePath = "" }) {
                    Text("Remove photo", color = PosColors.Danger)
                }
            }
        }
        Text("Photos are stored in Firebase Storage and show on every device.", style = MaterialTheme.typography.bodySmall, color = PosColors.Muted)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("On sale", Modifier.weight(1f))
            Switch(checked = available, onCheckedChange = { available = it })
        }
        HorizontalDivider(color = PosColors.Border)
        Text("Recipe (per serving)", style = MaterialTheme.typography.titleSmall)
        Text("These ingredients are deducted from inventory each time the product is sold.", style = MaterialTheme.typography.bodySmall, color = PosColors.Muted)
        if (inventory.isEmpty()) Text("Add items in Inventory to build recipes.", style = MaterialTheme.typography.bodySmall, color = PosColors.Muted)
        recipe.forEachIndexed { index, line ->
            RecipeRow(
                line, inventory,
                onChange = { recipe[index] = it },
                onRemove = { recipe.removeAt(index) },
            )
        }
        if (inventory.isNotEmpty()) TextButton(onClick = { recipe.add(RecipeLine(inventory.first().id, 0)) }) { Text("Add ingredient", color = PosColors.Orange) }
    }
}

@Composable
private fun RecipeRow(line: RecipeLine, inventory: List<InventoryItem>, onChange: (RecipeLine) -> Unit, onRemove: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val item = inventory.firstOrNull { it.id == line.inventoryItemId }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            OutlinedButton(onClick = { open = true }, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                Text(item?.name ?: "Choose item", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                inventory.forEach { inv ->
                    DropdownMenuItem(text = { Text("${inv.name} (${inv.unit.base})") }, onClick = { onChange(line.copy(inventoryItemId = inv.id)); open = false })
                }
            }
        }
        OutlinedTextField(
            value = if (line.quantity == 0) "" else line.quantity.toString(),
            onValueChange = { onChange(line.copy(quantity = it.filter(Char::isDigit).take(6).toIntOrNull() ?: 0)) },
            label = { Text(item?.unit?.base ?: "qty") }, singleLine = true, modifier = Modifier.width(96.dp),
        )
        IconButton(onClick = onRemove) { Icon(Icons.Rounded.Close, contentDescription = "Remove ingredient", tint = PosColors.Muted) }
    }
}

private fun parseSizes(text: String): List<SizeOption> = text.split(",").mapNotNull { part ->
    val name = part.substringBefore("=").trim()
    if (name.isBlank()) null else SizeOption(name, parseMoney(part.substringAfter("=", "0")) ?: 0)
}
