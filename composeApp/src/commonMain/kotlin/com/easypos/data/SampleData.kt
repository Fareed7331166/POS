package com.easypos.data

import com.easypos.model.Category
import com.easypos.model.InventoryItem
import com.easypos.model.InventoryUnit
import com.easypos.model.KitchenStation
import com.easypos.model.Product
import com.easypos.model.RecipeLine
import com.easypos.model.SizeOption

/** Demo menu matching the Figma screens. Load it from Menu > "Load sample menu". Prices in paisa. */
object SampleData {
    val inventory = listOf(
        InventoryItem("inv-beans", "Coffee beans", InventoryUnit.GRAM, 5_000, 1_000, 450_000, "Local roaster"),
        InventoryItem("inv-milk", "Milk", InventoryUnit.ML, 20_000, 5_000, 28_000, "Dairy supplier"),
        InventoryItem("inv-ice", "Ice", InventoryUnit.GRAM, 10_000, 2_000, 5_000),
        InventoryItem("inv-choc", "Chocolate syrup", InventoryUnit.ML, 2_000, 500, 120_000),
        InventoryItem("inv-eggs", "Eggs", InventoryUnit.PIECE, 120, 24, 4_000),
        InventoryItem("inv-bread", "Bread slices", InventoryUnit.PIECE, 200, 40, 2_500),
        InventoryItem("inv-cheese", "Cheese", InventoryUnit.GRAM, 4_000, 1_000, 220_000),
        InventoryItem("inv-chicken", "Chicken", InventoryUnit.GRAM, 8_000, 2_000, 110_000),
        InventoryItem("inv-pasta", "Pasta", InventoryUnit.GRAM, 6_000, 1_500, 60_000),
        InventoryItem("inv-flour", "Flour", InventoryUnit.GRAM, 10_000, 2_000, 18_000),
    )

    val categories = listOf(
        Category("cat-coffee", "Coffee", "coffee", listOf("Ice Coffee", "Americano", "Brewed Coffee", "Flavored Coffee"), 1),
        Category("cat-bev", "Beverages", "drinks", listOf("Juice", "Soft drinks", "Tea"), 2),
        Category("cat-food", "Food", "food", listOf("Chicken", "Pasta", "Sandwich", "Pizza"), 3),
        Category("cat-app", "Appetizer", "appetizer", listOf("Fries", "Wings"), 4),
        Category("cat-bake", "Bakeries", "bakery", listOf("Croissant", "Bagel", "Cake"), 5),
    )

    val stations = listOf(
        KitchenStation("st-bar", "Bar", listOf("cat-coffee", "cat-bev"), sortOrder = 1),
        KitchenStation(KitchenStation.DEFAULT_ID, "Kitchen", listOf("cat-food", "cat-app"), sortOrder = 2),
        KitchenStation("st-bakery", "Bakery", listOf("cat-bake"), sortOrder = 3),
    )

    private val sizes = listOf(SizeOption("Regular", 0), SizeOption("Large", 15_000))
    private fun coffee(beans: Int, milk: Int = 0, extra: List<RecipeLine> = emptyList()) =
        listOf(RecipeLine("inv-beans", beans)) + (if (milk > 0) listOf(RecipeLine("inv-milk", milk)) else emptyList()) + extra

    val products = listOf(
        Product("p-cortado", "Cortado", "cat-coffee", "Brewed Coffee", 55_000, sizes = sizes, recipe = coffee(18, 60), sortOrder = 1),
        Product("p-frappe", "Frappé Mocha", "cat-coffee", "Ice Coffee", 75_000, sizes = sizes, recipe = coffee(18, 150, listOf(RecipeLine("inv-ice", 150), RecipeLine("inv-choc", 30))), sortOrder = 2),
        Product("p-cappuccino", "Cappuccino", "cat-coffee", "Brewed Coffee", 60_000, sizes = sizes, recipe = coffee(18, 150), sortOrder = 3),
        Product("p-mocha-cortado", "Mocha Cortado", "cat-coffee", "Flavored Coffee", 65_000, recipe = coffee(18, 60, listOf(RecipeLine("inv-choc", 20))), sortOrder = 4),
        Product("p-americano", "Americano", "cat-coffee", "Americano", 45_000, sizes = sizes, recipe = coffee(18), sortOrder = 5),
        Product("p-flatwhite", "Flat White", "cat-coffee", "Brewed Coffee", 60_000, recipe = coffee(18, 120), sortOrder = 6),
        Product("p-icecoffee", "Ice Coffee", "cat-coffee", "Ice Coffee", 60_000, recipe = coffee(18, 120, listOf(RecipeLine("inv-ice", 150))), sortOrder = 7),
        Product("p-espresso", "Espresso", "cat-coffee", "Brewed Coffee", 40_000, recipe = coffee(18), sortOrder = 8),
        Product("p-lemonade", "Fresh Lemonade", "cat-bev", "Juice", 35_000, recipe = listOf(RecipeLine("inv-ice", 100)), sortOrder = 1),
        Product("p-tea", "Doodh Patti", "cat-bev", "Tea", 25_000, recipe = listOf(RecipeLine("inv-milk", 150)), sortOrder = 2),
        Product("p-pizza", "Cheese & Tomato Pizza", "cat-food", "Pizza", 145_000, recipe = listOf(RecipeLine("inv-flour", 200), RecipeLine("inv-cheese", 120)), sortOrder = 1),
        Product("p-ham", "Smoky Chicken & Cheese", "cat-food", "Sandwich", 95_000, recipe = listOf(RecipeLine("inv-bread", 2), RecipeLine("inv-chicken", 100), RecipeLine("inv-cheese", 30)), sortOrder = 2),
        Product("p-egg", "Poached Egg & Toast", "cat-food", "Sandwich", 65_000, recipe = listOf(RecipeLine("inv-eggs", 2), RecipeLine("inv-bread", 2)), sortOrder = 3),
        Product("p-pesto", "Pesto Pasta Salad", "cat-food", "Pasta", 110_000, recipe = listOf(RecipeLine("inv-pasta", 150)), sortOrder = 4),
        Product("p-macncheese", "Creamy Mac & Cheese", "cat-food", "Pasta", 95_000, recipe = listOf(RecipeLine("inv-pasta", 150), RecipeLine("inv-cheese", 60)), sortOrder = 5),
        Product("p-grilled", "Grilled Chicken", "cat-food", "Chicken", 135_000, recipe = listOf(RecipeLine("inv-chicken", 250)), sortOrder = 6),
        Product("p-wings", "Hot Wings", "cat-app", "Wings", 85_000, recipe = listOf(RecipeLine("inv-chicken", 200)), sortOrder = 1),
        Product("p-fries", "Masala Fries", "cat-app", "Fries", 40_000, sortOrder = 2),
        Product("p-croissant", "Butter Croissant", "cat-bake", "Croissant", 35_000, recipe = listOf(RecipeLine("inv-flour", 60)), sortOrder = 1),
        Product("p-bagel", "Cream Cheese Bagel", "cat-bake", "Bagel", 45_000, recipe = listOf(RecipeLine("inv-flour", 90), RecipeLine("inv-cheese", 30)), sortOrder = 2),
    )
}
