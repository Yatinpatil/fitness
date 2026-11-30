package com.fittrack.data.seed

import com.fittrack.data.db.FoodItemEntity
import com.fittrack.data.db.FoodUnit
import java.time.LocalDate
import com.fittrack.domain.model.FoodCategory as C

/**
 * Built-in food catalog: common Indian home, street and everyday foods with household measures.
 *
 * Values are per 100 g (per 100 ml for drinks), estimated from typical published composition data
 * (IFCT 2017, USDA FoodData Central) and common home recipes. Cooked dishes vary a lot, mostly with oil and
 * ghee, so every number is an estimate. Bump [VERSION] when entries change; the app re-syncs built-in rows
 * and keeps favourites.
 */
object FoodSeed {
    const val VERSION = 1
    val UPDATED: LocalDate = LocalDate.of(2026, 11, 30)
    const val SOURCE = "FitTrack built-in estimates (typical IFCT 2017 / USDA values and home recipes)"

    const val ABOUT = "Estimates per 100 g (or 100 ml), from typical published values (IFCT 2017, USDA FoodData Central) " +
        "and common home recipes. Not lab-measured: home cooking varies a lot, mostly in oil and ghee, so treat totals as ±20%."

    const val SERVING_ASSUMPTIONS = "Katori (small bowl) ≈ 150 g of dal, sabzi or rice. Plate of rice ≈ 250 g. " +
        "Roti ≈ 40 g. Glass ≈ 200–250 ml, cup of tea ≈ 120 ml. Dals and sabzis assume about 1 tsp oil or ghee per katori."

    /** Drinks whose calories mostly come from alcohol (≈7 kcal/g), which isn't part of protein/carbs/fat. */
    val alcoholic = setOf("beer", "wine", "spirits")

    val all: List<FoodItemEntity> by lazy {
        breads + grains + southIndian + legumes + vegetables + dairy + eggs + meat + snacks + sweets + fruit + nuts + drinks + other
    }

    private fun f(
        id: String, name: String, cat: C, kcal: Int, protein: Double, carbs: Double, fat: Double, fiber: Double?,
        vararg units: Pair<String, Number>, aliases: String = "", note: String = "", liquid: Boolean = false,
    ) = FoodItemEntity(
        id = id, name = name, aliases = aliases, category = cat,
        kcal = kcal.toDouble(), proteinG = protein, carbsG = carbs, fatG = fat, fiberG = fiber, liquid = liquid,
        units = units.map { (n, g) -> FoodUnit(n, g.toDouble()) }, note = note,
        source = SOURCE, sourceUpdatedAt = UPDATED,
    )

    private fun d(
        id: String, name: String, kcal: Int, protein: Double, carbs: Double, fat: Double, fiber: Double?,
        vararg units: Pair<String, Number>, aliases: String = "", note: String = "",
    ) = f(id, name, C.DRINKS, kcal, protein, carbs, fat, fiber, *units, aliases = aliases, note = note, liquid = true)

    private val breads = listOf(
        f("roti", "Roti / chapati", C.BREAD, 260, 8.5, 53.0, 1.5, 7.0, "roti" to 40,
            aliases = "chapati chapathi phulka fulka rotli wheat", note = "Plain, no ghee. A medium roti ≈ 40 g."),
        f("roti_ghee", "Roti with ghee", C.BREAD, 318, 7.7, 48.2, 10.5, 6.4, "roti" to 44,
            aliases = "chapati phulka ghee", note = "About ½ tsp ghee per roti."),
        f("paratha", "Paratha (plain)", C.BREAD, 320, 7.5, 45.0, 13.0, 5.0, "piece" to 70, aliases = "parantha parotta laccha"),
        f("aloo_paratha", "Aloo paratha", C.BREAD, 250, 5.5, 35.0, 10.0, 3.5, "piece" to 120, aliases = "potato paratha parantha"),
        f("paneer_paratha", "Paneer paratha", C.BREAD, 270, 9.5, 31.0, 12.0, 3.5, "piece" to 120, aliases = "parantha"),
        f("puri", "Puri", C.BREAD, 360, 7.0, 45.0, 17.0, 4.0, "piece" to 25, aliases = "poori"),
        f("bhatura", "Bhatura", C.BREAD, 330, 7.5, 42.0, 15.0, 2.0, "piece" to 80, aliases = "bhature chole"),
        f("naan", "Naan (plain)", C.BREAD, 290, 9.6, 50.0, 5.7, 2.2, "piece" to 90, aliases = "nan tandoori"),
        f("butter_naan", "Butter naan", C.BREAD, 320, 9.0, 49.0, 9.5, 2.0, "piece" to 100, aliases = "nan"),
        f("jowar_roti", "Jowar bhakri / roti", C.BREAD, 244, 7.3, 51.0, 1.3, 6.8, "piece" to 50,
            aliases = "jowar bhakri jolada rotti sorghum millet"),
        f("bajra_roti", "Bajra roti", C.BREAD, 253, 8.1, 47.0, 3.5, 8.0, "piece" to 50, aliases = "bajra bhakri pearl millet"),
        f("thepla", "Thepla (methi)", C.BREAD, 310, 8.0, 42.0, 12.0, 5.0, "piece" to 40, aliases = "methi thepla"),
        f("bread_white", "Bread, white", C.BREAD, 265, 9.0, 49.0, 3.2, 2.7, "slice" to 25, aliases = "toast sandwich bread"),
        f("bread_brown", "Bread, brown / whole wheat", C.BREAD, 250, 12.5, 41.0, 3.5, 6.0, "slice" to 28, aliases = "toast atta multigrain"),
        f("pav", "Pav (bun)", C.BREAD, 280, 8.5, 52.0, 4.0, 2.0, "piece" to 40, aliases = "pao bun ladi"),
    )

    private val grains = listOf(
        f("rice", "Rice, cooked (white)", C.GRAINS, 130, 2.7, 28.2, 0.3, 0.4, "katori" to 150, "cup" to 160, "plate" to 250,
            aliases = "chawal bhaat steamed plain rice annam", note = "Katori ≈ 150 g cooked, plate ≈ 250 g."),
        f("brown_rice", "Brown rice, cooked", C.GRAINS, 123, 2.7, 25.6, 1.0, 1.6, "katori" to 150, "cup" to 160, aliases = "chawal"),
        f("jeera_rice", "Jeera rice", C.GRAINS, 160, 2.9, 28.0, 4.0, 0.6, "katori" to 150, "plate" to 250, aliases = "cumin rice"),
        f("pulao", "Veg pulao", C.GRAINS, 150, 3.3, 24.0, 4.5, 1.5, "katori" to 150, "plate" to 250, aliases = "pulav pilaf"),
        f("chicken_biryani", "Chicken biryani", C.GRAINS, 180, 8.5, 21.0, 6.8, 0.8, "plate" to 350, "katori" to 150, aliases = "biriyani"),
        f("veg_biryani", "Veg biryani", C.GRAINS, 160, 3.5, 24.0, 5.5, 1.6, "plate" to 300, "katori" to 150, aliases = "biriyani"),
        f("khichdi", "Khichdi (dal + rice)", C.GRAINS, 120, 4.5, 20.0, 2.5, 1.8, "katori" to 150, "bowl" to 250, aliases = "khichri kitchari"),
        f("curd_rice", "Curd rice", C.GRAINS, 130, 3.5, 20.0, 3.8, 0.4, "katori" to 150, "bowl" to 250, aliases = "dahi rice thayir sadam mosaranna"),
        f("lemon_rice", "Lemon rice", C.GRAINS, 165, 3.0, 27.0, 5.0, 1.0, "katori" to 150, "plate" to 250, aliases = "chitranna"),
        f("fried_rice", "Fried rice (veg)", C.GRAINS, 165, 3.5, 26.0, 5.5, 1.2, "plate" to 250, "katori" to 150, aliases = "schezwan"),
        f("poha", "Poha", C.GRAINS, 175, 3.5, 28.0, 5.5, 1.5, "plate" to 150, "katori" to 100, aliases = "pohe aval flattened rice"),
        f("upma", "Upma (rava)", C.GRAINS, 150, 3.7, 22.0, 5.2, 1.5, "plate" to 200, "katori" to 150, aliases = "uppittu rava sooji suji"),
        f("sabudana_khichdi", "Sabudana khichdi", C.GRAINS, 200, 2.0, 32.0, 7.5, 1.0, "plate" to 200, "katori" to 150, aliases = "sago tapioca"),
        f("oats_cooked", "Oats porridge (in water)", C.GRAINS, 71, 2.5, 12.0, 1.5, 1.7, "bowl" to 250, aliases = "oatmeal"),
        f("oats_dry", "Oats, rolled (dry)", C.GRAINS, 379, 13.2, 67.7, 6.5, 10.1, "cup" to 80, "tbsp" to 6, aliases = "oatmeal rolled"),
        f("daliya", "Daliya (broken wheat), cooked", C.GRAINS, 83, 3.1, 18.6, 0.2, 4.5, "katori" to 150, "bowl" to 250,
            aliases = "dalia bulgur lapsi"),
        f("quinoa", "Quinoa, cooked", C.GRAINS, 120, 4.4, 21.3, 1.9, 2.8, "katori" to 150),
        f("cornflakes", "Cornflakes", C.GRAINS, 357, 7.5, 84.0, 0.4, 3.3, "bowl" to 30, aliases = "cereal"),
        f("muesli", "Muesli", C.GRAINS, 370, 10.0, 66.0, 6.0, 7.5, "bowl" to 50, aliases = "granola cereal"),
        f("pasta", "Pasta in tomato sauce", C.GRAINS, 140, 4.5, 23.0, 3.5, 2.0, "plate" to 250, "katori" to 150,
            aliases = "spaghetti penne macaroni"),
        f("noodles", "Hakka noodles / chowmein", C.GRAINS, 170, 4.0, 25.0, 6.0, 1.6, "plate" to 250, aliases = "chow mein"),
        f("instant_noodles", "Instant noodles (dry pack)", C.GRAINS, 430, 8.5, 61.0, 16.5, 2.5, "packet" to 70,
            aliases = "maggi ramen yippee", note = "Dry noodle cake + tastemaker. A small pack ≈ 70 g."),
    )

    private val southIndian = listOf(
        f("idli", "Idli", C.SOUTH_INDIAN, 140, 4.5, 29.0, 0.4, 1.2, "piece" to 40, aliases = "idly"),
        f("dosa", "Dosa (plain)", C.SOUTH_INDIAN, 185, 4.0, 29.0, 6.0, 1.0, "piece" to 90, aliases = "dosai dose sada"),
        f("masala_dosa", "Masala dosa", C.SOUTH_INDIAN, 170, 3.5, 25.0, 6.3, 1.8, "piece" to 220, aliases = "dosai dose"),
        f("uttapam", "Uttapam", C.SOUTH_INDIAN, 160, 4.5, 26.0, 4.2, 1.5, "piece" to 120, aliases = "uthappam"),
        f("medu_vada", "Medu vada", C.SOUTH_INDIAN, 290, 9.0, 28.0, 16.0, 4.5, "piece" to 50, aliases = "vadai uddina vade wada"),
        f("sambar", "Sambar", C.SOUTH_INDIAN, 75, 3.3, 9.5, 2.6, 2.2, "katori" to 150, aliases = "sambhar"),
        f("rasam", "Rasam", C.SOUTH_INDIAN, 30, 1.0, 4.5, 1.0, 0.6, "katori" to 150, aliases = "saaru"),
        f("coconut_chutney", "Coconut chutney", C.SOUTH_INDIAN, 200, 2.5, 8.0, 18.0, 4.0, "tbsp" to 15, "katori" to 60),
        f("pongal", "Pongal (ven pongal)", C.SOUTH_INDIAN, 170, 4.5, 22.0, 7.0, 1.2, "katori" to 150, "plate" to 200, aliases = "khara"),
        f("appam", "Appam", C.SOUTH_INDIAN, 175, 3.0, 31.0, 4.2, 1.0, "piece" to 50),
    )

    private val legumes = listOf(
        f("dal", "Dal (toor, home-style)", C.LEGUMES, 100, 5.0, 13.0, 3.2, 2.8, "katori" to 150,
            aliases = "daal dhal toor arhar tuvar varan paruppu lentils", note = "Thin home dal with about 1 tsp oil or ghee per katori."),
        f("dal_fry", "Dal fry / dal tadka", C.LEGUMES, 130, 6.0, 14.0, 5.5, 3.0, "katori" to 150, aliases = "daal dhal tadka"),
        f("moong_dal", "Moong dal", C.LEGUMES, 95, 5.6, 12.0, 2.7, 2.5, "katori" to 150, aliases = "mung daal yellow dal"),
        f("masoor_dal", "Masoor dal", C.LEGUMES, 100, 6.0, 13.0, 2.8, 3.0, "katori" to 150, aliases = "red lentil daal"),
        f("dal_makhani", "Dal makhani", C.LEGUMES, 150, 5.5, 13.0, 8.5, 3.5, "katori" to 150, aliases = "maa ki dal kaali daal"),
        f("chole", "Chole / chana masala", C.LEGUMES, 140, 6.0, 17.0, 5.5, 5.0, "katori" to 150, aliases = "chhole chickpea curry chana"),
        f("rajma", "Rajma (curry)", C.LEGUMES, 120, 5.5, 15.0, 4.2, 4.5, "katori" to 150, aliases = "kidney beans"),
        f("kadhi", "Kadhi", C.LEGUMES, 85, 3.0, 7.0, 5.0, 0.5, "katori" to 150, aliases = "kadi"),
        f("sprouts", "Moong sprouts", C.LEGUMES, 30, 3.0, 5.9, 0.2, 1.8, "katori" to 100, aliases = "sprouted mung salad"),
        f("chana_boiled", "Chickpeas, boiled", C.LEGUMES, 164, 8.9, 27.4, 2.6, 7.6, "katori" to 150, aliases = "kabuli chana garbanzo"),
        f("kala_chana", "Kala chana, boiled", C.LEGUMES, 150, 8.5, 24.0, 2.4, 7.0, "katori" to 120, aliases = "black chickpeas chana"),
        f("roasted_chana", "Roasted chana", C.LEGUMES, 370, 20.0, 58.0, 5.5, 15.0, "handful" to 30, aliases = "bhuna chana chickpeas"),
        f("soya_chunks", "Soya chunks (dry)", C.LEGUMES, 345, 52.0, 33.0, 0.5, 13.0, "handful" to 25, aliases = "nutrela soy meal maker"),
        f("soya_curry", "Soya chunk curry", C.LEGUMES, 120, 10.0, 8.0, 5.5, 3.0, "katori" to 150, aliases = "soya chunks nutrela"),
        f("misal", "Misal / usal", C.LEGUMES, 130, 5.5, 15.0, 5.5, 4.0, "bowl" to 250, "katori" to 150, aliases = "misal pav usal"),
    )

    private val vegetables = listOf(
        f("mixed_veg", "Mixed veg sabzi", C.VEGETABLES, 90, 2.5, 9.0, 5.0, 3.0, "katori" to 150,
            aliases = "sabji subzi bhaji vegetable curry"),
        f("aloo_sabzi", "Aloo sabzi (potato)", C.VEGETABLES, 120, 2.0, 16.0, 5.5, 2.0, "katori" to 150, aliases = "batata bhaji potato sabji"),
        f("aloo_gobi", "Aloo gobi", C.VEGETABLES, 95, 2.4, 10.0, 5.2, 2.8, "katori" to 150, aliases = "cauliflower potato"),
        f("bhindi", "Bhindi fry (okra)", C.VEGETABLES, 110, 2.5, 9.0, 7.2, 3.5, "katori" to 100, aliases = "okra ladyfinger bhendi"),
        f("palak_paneer", "Palak paneer", C.VEGETABLES, 145, 6.8, 5.0, 11.0, 1.8, "katori" to 150, aliases = "saag paneer spinach"),
        f("paneer_butter_masala", "Paneer butter masala", C.VEGETABLES, 230, 8.0, 8.0, 19.0, 1.0, "katori" to 150,
            aliases = "paneer makhani shahi paneer"),
        f("matar_paneer", "Matar paneer", C.VEGETABLES, 160, 7.0, 8.0, 11.5, 2.5, "katori" to 150, aliases = "mutter peas paneer"),
        f("paneer_bhurji", "Paneer bhurji", C.VEGETABLES, 230, 13.0, 4.5, 18.0, 0.8, "katori" to 120, aliases = "scrambled paneer"),
        f("baingan_bharta", "Baingan bharta", C.VEGETABLES, 90, 2.0, 8.0, 6.0, 3.5, "katori" to 150, aliases = "brinjal eggplant vangi bharit"),
        f("lauki", "Lauki / dudhi sabzi", C.VEGETABLES, 55, 1.2, 5.5, 3.2, 1.8, "katori" to 150, aliases = "bottle gourd ghiya sorakaya"),
        f("cabbage", "Cabbage sabzi", C.VEGETABLES, 70, 1.8, 7.0, 4.0, 2.6, "katori" to 150, aliases = "patta gobi poriyal"),
        f("beans_poriyal", "Beans sabzi / poriyal", C.VEGETABLES, 80, 2.2, 7.5, 4.8, 3.2, "katori" to 150, aliases = "french beans thoran"),
        f("saag", "Sarson ka saag", C.VEGETABLES, 95, 3.2, 6.5, 6.5, 3.0, "katori" to 150, aliases = "mustard greens palak methi"),
        f("salad", "Green salad", C.VEGETABLES, 20, 0.8, 4.0, 0.2, 1.3, "bowl" to 150, "katori" to 100,
            aliases = "cucumber tomato onion kachumber"),
        f("raita", "Raita", C.VEGETABLES, 60, 2.8, 4.5, 3.4, 0.4, "katori" to 100, aliases = "boondi cucumber"),
        f("boiled_potato", "Potato, boiled", C.VEGETABLES, 87, 1.9, 20.0, 0.1, 1.8, "piece" to 150, aliases = "aloo batata"),
        f("sweet_potato", "Sweet potato, boiled", C.VEGETABLES, 76, 1.4, 17.7, 0.1, 2.5, "piece" to 130, aliases = "shakarkandi ratalu"),
        f("corn", "Sweet corn, boiled", C.VEGETABLES, 96, 3.4, 21.0, 1.5, 2.4, "cob" to 100, "cup" to 150, aliases = "bhutta makka maize"),
    )

    private val dairy = listOf(
        f("paneer", "Paneer", C.DAIRY, 265, 18.3, 1.2, 20.8, 0.0, "piece" to 25, "katori" to 100,
            aliases = "cottage cheese", note = "Full-fat. A cube ≈ 25 g."),
        f("paneer_lowfat", "Paneer (low-fat)", C.DAIRY, 190, 22.0, 4.0, 9.5, 0.0, "piece" to 25, "katori" to 100, aliases = "cottage cheese"),
        f("tofu", "Tofu (firm)", C.DAIRY, 144, 17.3, 2.8, 8.7, 2.3, "piece" to 50, "katori" to 100, aliases = "soy paneer bean curd"),
        f("curd", "Curd / dahi", C.DAIRY, 61, 3.5, 4.7, 3.3, 0.0, "katori" to 100, "cup" to 245, "tbsp" to 15,
            aliases = "yogurt yoghurt plain"),
        f("greek_yogurt", "Greek yogurt (plain, low-fat)", C.DAIRY, 73, 9.9, 3.9, 1.9, 0.0, "cup" to 170, "katori" to 100,
            aliases = "hung curd skyr"),
        d("milk_toned", "Milk, toned", 58, 3.1, 4.7, 3.0, 0.0, "glass" to 200, "cup" to 150, aliases = "doodh", note = "3% fat."),
        d("milk_full", "Milk, full-cream", 88, 3.2, 4.9, 6.0, 0.0, "glass" to 200, "cup" to 150, aliases = "doodh whole buffalo"),
        d("milk_double_toned", "Milk, double-toned / skimmed", 46, 3.2, 4.7, 1.5, 0.0, "glass" to 200, "cup" to 150,
            aliases = "doodh skim low fat"),
        d("buttermilk", "Buttermilk / chaas", 25, 1.4, 2.0, 1.2, 0.0, "glass" to 250, aliases = "chhaas mattha majjige moru"),
        d("lassi", "Lassi (sweet)", 95, 2.9, 14.0, 3.0, 0.0, "glass" to 250),
        f("ghee", "Ghee", C.DAIRY, 896, 0.0, 0.0, 99.5, 0.0, "tsp" to 5, "tbsp" to 14, aliases = "clarified butter"),
        f("butter", "Butter", C.DAIRY, 717, 0.9, 0.1, 81.0, 0.0, "tsp" to 5, "tbsp" to 14, aliases = "makhan"),
        f("cheese_slice", "Cheese slice (processed)", C.DAIRY, 320, 18.0, 5.0, 25.0, 0.0, "slice" to 20, aliases = "cheese"),
        f("whey", "Whey protein powder", C.DAIRY, 390, 75.0, 10.0, 5.5, 0.0, "scoop" to 30,
            aliases = "protein shake powder isolate", note = "Typical whey concentrate; your brand's label is more accurate."),
    )

    private val eggs = listOf(
        f("egg_boiled", "Egg, boiled", C.EGGS, 155, 12.6, 1.1, 10.6, 0.0, "egg" to 50, aliases = "anda hard boiled"),
        f("omelette", "Omelette", C.EGGS, 170, 10.5, 2.0, 13.5, 0.3, "omelette (2 eggs)" to 120, aliases = "omelet anda masala"),
        f("egg_bhurji", "Egg bhurji", C.EGGS, 185, 10.5, 3.0, 14.5, 0.5, "serving (2 eggs)" to 120, aliases = "scrambled eggs anda"),
        f("egg_white", "Egg white, boiled", C.EGGS, 52, 10.9, 0.7, 0.2, 0.0, "egg white" to 33),
        f("egg_curry", "Egg curry", C.EGGS, 150, 8.0, 5.0, 11.0, 1.0, "katori" to 150, aliases = "anda curry"),
    )

    private val meat = listOf(
        f("chicken_breast", "Chicken breast, grilled", C.MEAT_FISH, 165, 31.0, 0.0, 3.6, 0.0, "piece" to 120, aliases = "boneless"),
        f("chicken_curry", "Chicken curry", C.MEAT_FISH, 150, 13.0, 4.0, 9.0, 0.8, "katori" to 150, aliases = "chicken gravy murgh masala"),
        f("butter_chicken", "Butter chicken", C.MEAT_FISH, 210, 12.5, 6.0, 15.0, 0.5, "katori" to 150, aliases = "murgh makhani"),
        f("tandoori_chicken", "Tandoori chicken", C.MEAT_FISH, 165, 25.0, 3.0, 6.0, 0.5, "piece" to 100,
            aliases = "tandoor leg", note = "Piece = about 100 g of meat (off the bone)."),
        f("chicken_tikka", "Chicken tikka", C.MEAT_FISH, 150, 24.0, 3.0, 5.0, 0.3, "piece" to 30, aliases = "kebab kabab"),
        f("mutton_curry", "Mutton curry", C.MEAT_FISH, 200, 14.0, 4.0, 14.5, 0.8, "katori" to 150, aliases = "goat lamb gosht rogan josh"),
        f("keema", "Keema (mince curry)", C.MEAT_FISH, 220, 15.0, 5.0, 16.0, 1.0, "katori" to 150, aliases = "kheema qeema mince"),
        f("fish_curry", "Fish curry", C.MEAT_FISH, 130, 14.0, 4.0, 6.5, 0.5, "katori" to 150, aliases = "machli meen kari"),
        f("fish_fried", "Fish fry", C.MEAT_FISH, 220, 20.0, 6.0, 13.0, 0.3, "piece" to 80, aliases = "fried fish pomfret surmai rava"),
        f("fish_grilled", "Fish, grilled", C.MEAT_FISH, 140, 24.0, 0.0, 4.5, 0.0, "piece" to 100, aliases = "machli"),
        f("prawn_curry", "Prawn curry", C.MEAT_FISH, 120, 14.0, 4.0, 5.5, 0.5, "katori" to 150, aliases = "shrimp jhinga kolambi"),
    )

    private val snacks = listOf(
        f("samosa", "Samosa", C.SNACKS, 290, 5.0, 30.0, 17.0, 2.5, "piece" to 80, aliases = "samsa"),
        f("pakora", "Pakora / bhajji", C.SNACKS, 300, 7.0, 28.0, 18.0, 4.0, "piece" to 20, aliases = "pakoda bhaji bhajiya onion"),
        f("vada_pav", "Vada pav", C.SNACKS, 230, 5.5, 32.0, 9.0, 2.5, "piece" to 130, aliases = "wada pao batata vada"),
        f("pav_bhaji", "Pav bhaji (bhaji only)", C.SNACKS, 115, 2.5, 13.0, 6.0, 2.8, "katori" to 150, note = "Log the pav separately."),
        f("dhokla", "Dhokla", C.SNACKS, 160, 6.5, 25.0, 4.0, 2.0, "piece" to 30, aliases = "khaman"),
        f("pani_puri", "Pani puri", C.SNACKS, 165, 3.5, 26.0, 5.5, 2.0, "piece" to 20, "plate (6)" to 120,
            aliases = "golgappa puchka gol gappe"),
        f("bhel", "Bhel puri", C.SNACKS, 200, 5.0, 32.0, 6.0, 3.0, "plate" to 120, aliases = "bhelpuri chaat"),
        f("kachori", "Kachori", C.SNACKS, 390, 8.0, 40.0, 22.0, 4.0, "piece" to 60),
        f("aloo_tikki", "Aloo tikki", C.SNACKS, 180, 3.0, 24.0, 8.5, 2.3, "piece" to 60, aliases = "potato patty cutlet"),
        f("namkeen", "Namkeen / bhujia", C.SNACKS, 550, 14.0, 45.0, 35.0, 6.0, "handful" to 25, "katori" to 50,
            aliases = "sev mixture chivda farsan"),
        f("chips", "Potato chips", C.SNACKS, 536, 7.0, 53.0, 35.0, 4.4, "small packet" to 26, "handful" to 15, aliases = "wafers crisps"),
        f("biscuits", "Biscuits (Marie / glucose)", C.SNACKS, 450, 7.0, 76.0, 13.0, 1.5, "biscuit" to 7, aliases = "cookies"),
        f("sandwich", "Veg sandwich (grilled)", C.SNACKS, 220, 6.5, 30.0, 8.5, 2.5, "piece" to 150, aliases = "toast"),
        f("pizza", "Pizza (cheese)", C.SNACKS, 266, 11.0, 33.0, 10.0, 2.3, "slice" to 90, aliases = "margherita"),
        f("burger", "Burger (veg)", C.SNACKS, 240, 6.5, 32.0, 9.5, 2.5, "piece" to 150, aliases = "aloo tikki burger"),
        f("momos_veg", "Momos (veg, steamed)", C.SNACKS, 150, 4.5, 24.0, 4.0, 1.8, "piece" to 28, aliases = "dumplings momo"),
        f("momos_chicken", "Momos (chicken, steamed)", C.SNACKS, 180, 9.0, 20.0, 6.5, 1.0, "piece" to 30, aliases = "dumplings momo"),
        f("kathi_roll", "Kathi roll (chicken)", C.SNACKS, 230, 11.0, 25.0, 9.5, 1.5, "piece" to 200, aliases = "frankie wrap roll"),
        f("paneer_tikka", "Paneer tikka", C.SNACKS, 230, 15.0, 5.0, 17.0, 1.0, "piece" to 30),
        f("papad", "Papad (roasted)", C.SNACKS, 340, 20.0, 58.0, 3.0, 9.0, "piece" to 12, aliases = "papadum appalam"),
        f("makhana", "Makhana (roasted)", C.SNACKS, 350, 9.7, 77.0, 0.5, 7.0, "bowl" to 30, "handful" to 10,
            aliases = "fox nuts lotus seeds phool"),
        f("chikki", "Chikki (peanut)", C.SNACKS, 500, 14.0, 55.0, 25.0, 4.0, "piece" to 20, aliases = "gajak"),
    )

    private val sweets = listOf(
        f("gulab_jamun", "Gulab jamun", C.SWEETS, 330, 5.0, 50.0, 12.5, 0.5, "piece" to 40),
        f("rasgulla", "Rasgulla", C.SWEETS, 200, 4.5, 40.0, 2.5, 0.0, "piece" to 50, aliases = "rosogolla"),
        f("jalebi", "Jalebi", C.SWEETS, 400, 3.0, 64.0, 15.0, 0.5, "piece" to 25),
        f("kheer", "Kheer", C.SWEETS, 140, 3.8, 21.0, 4.5, 0.2, "katori" to 150, aliases = "payasam rice pudding payesh"),
        f("gajar_halwa", "Gajar halwa", C.SWEETS, 190, 4.0, 26.0, 8.0, 1.8, "katori" to 100, aliases = "carrot halwa"),
        f("sooji_halwa", "Sooji halwa / sheera", C.SWEETS, 300, 4.0, 40.0, 14.0, 1.0, "katori" to 100, aliases = "rava kesari suji"),
        f("besan_ladoo", "Ladoo (besan)", C.SWEETS, 480, 9.0, 52.0, 27.0, 2.5, "piece" to 40, aliases = "laddu laddoo"),
        f("barfi", "Barfi / kaju katli", C.SWEETS, 450, 8.0, 55.0, 22.0, 1.0, "piece" to 20, aliases = "burfi katli"),
        f("ice_cream", "Ice cream (vanilla)", C.SWEETS, 207, 3.5, 24.0, 11.0, 0.7, "scoop" to 65, aliases = "kulfi"),
        f("dark_chocolate", "Dark chocolate (70%)", C.SWEETS, 600, 7.8, 46.0, 43.0, 11.0, "square" to 10),
        f("milk_chocolate", "Milk chocolate", C.SWEETS, 535, 7.7, 59.4, 29.7, 3.4, "square" to 10, aliases = "chocolate"),
        f("sugar", "Sugar", C.SWEETS, 387, 0.0, 100.0, 0.0, 0.0, "tsp" to 4, "tbsp" to 12, aliases = "cheeni shakkar"),
        f("jaggery", "Jaggery", C.SWEETS, 383, 0.4, 95.0, 0.1, 0.0, "piece" to 10, "tsp" to 5, aliases = "gur gud bellam vellam"),
        f("honey", "Honey", C.SWEETS, 304, 0.3, 82.4, 0.0, 0.2, "tsp" to 7, "tbsp" to 21, aliases = "shahad"),
    )

    private val fruit = listOf(
        f("banana", "Banana", C.FRUIT, 89, 1.1, 22.8, 0.3, 2.6, "piece" to 110, aliases = "kela"),
        f("apple", "Apple", C.FRUIT, 52, 0.3, 13.8, 0.2, 2.4, "piece" to 180, aliases = "seb"),
        f("mango", "Mango", C.FRUIT, 60, 0.8, 15.0, 0.4, 1.6, "piece" to 200, "cup" to 165, aliases = "aam alphonso"),
        f("orange", "Orange", C.FRUIT, 47, 0.9, 11.8, 0.1, 2.4, "piece" to 130, aliases = "santra mosambi"),
        f("papaya", "Papaya", C.FRUIT, 43, 0.5, 10.8, 0.3, 1.7, "cup" to 145, aliases = "papita"),
        f("guava", "Guava", C.FRUIT, 68, 2.6, 14.3, 1.0, 5.4, "piece" to 120, aliases = "amrood peru jamfal"),
        f("watermelon", "Watermelon", C.FRUIT, 30, 0.6, 7.6, 0.2, 0.4, "cup" to 150, "slice" to 280, aliases = "tarbooj kalingad"),
        f("grapes", "Grapes", C.FRUIT, 69, 0.7, 18.1, 0.2, 0.9, "cup" to 150, "katori" to 100, aliases = "angoor"),
        f("pomegranate", "Pomegranate (seeds)", C.FRUIT, 83, 1.7, 18.7, 1.2, 4.0, "katori" to 100, aliases = "anar dalimb"),
        f("chikoo", "Chikoo (sapota)", C.FRUIT, 83, 0.4, 20.0, 1.1, 5.3, "piece" to 85, aliases = "chiku sapodilla"),
        f("pineapple", "Pineapple", C.FRUIT, 50, 0.5, 13.1, 0.1, 1.4, "cup" to 165, aliases = "ananas"),
        f("pear", "Pear", C.FRUIT, 57, 0.4, 15.2, 0.1, 3.1, "piece" to 180, aliases = "nashpati"),
        f("dates", "Dates", C.FRUIT, 282, 2.5, 75.0, 0.4, 8.0, "piece" to 10, aliases = "khajur khajoor"),
        f("raisins", "Raisins", C.FRUIT, 299, 3.1, 79.2, 0.5, 3.7, "handful" to 20, "tbsp" to 9, aliases = "kishmish"),
    )

    private val nuts = listOf(
        f("peanuts", "Peanuts, roasted", C.NUTS, 585, 24.4, 21.3, 49.7, 8.0, "handful" to 30, "tbsp" to 9,
            aliases = "groundnut moongphali shengdana"),
        f("almonds", "Almonds", C.NUTS, 579, 21.2, 21.6, 49.9, 12.5, "handful" to 25, "piece" to 1.2, aliases = "badam"),
        f("cashews", "Cashews", C.NUTS, 553, 18.2, 30.2, 43.9, 3.3, "handful" to 25, aliases = "kaju"),
        f("walnuts", "Walnuts", C.NUTS, 654, 15.2, 13.7, 65.2, 6.7, "handful" to 25, aliases = "akhrot"),
        f("peanut_butter", "Peanut butter", C.NUTS, 588, 25.0, 20.0, 50.0, 6.0, "tbsp" to 16, "tsp" to 5),
        f("flax", "Flax seeds", C.NUTS, 534, 18.3, 28.9, 42.2, 27.3, "tbsp" to 10, aliases = "alsi linseed"),
    )

    private val drinks = listOf(
        d("chai", "Tea with milk & sugar", 50, 1.4, 7.5, 1.5, 0.0, "cup" to 120, aliases = "chai masala cutting",
            note = "About 1 tsp sugar per cup."),
        d("chai_nosugar", "Tea with milk, no sugar", 25, 1.3, 2.0, 1.3, 0.0, "cup" to 120, aliases = "chai sugarfree"),
        d("coffee_milk", "Coffee with milk & sugar", 60, 2.0, 8.0, 2.2, 0.0, "cup" to 150, aliases = "filter kaapi latte cappuccino"),
        d("black_coffee", "Black coffee / tea (no sugar)", 2, 0.1, 0.3, 0.0, 0.0, "cup" to 200, aliases = "green tea americano espresso"),
        d("fruit_juice", "Fruit juice (fresh)", 45, 0.7, 10.4, 0.2, 0.2, "glass" to 250, aliases = "orange mosambi juice"),
        d("sugarcane", "Sugarcane juice", 65, 0.2, 16.0, 0.0, 0.0, "glass" to 250, aliases = "ganna ras"),
        d("cola", "Soft drink (cola)", 42, 0.0, 10.6, 0.0, 0.0, "can" to 330, "glass" to 250, aliases = "coke pepsi thums up soda"),
        d("coconut_water", "Coconut water", 19, 0.7, 3.7, 0.2, 1.1, "glass" to 250, aliases = "nariyal pani tender"),
        d("beer", "Beer", 43, 0.5, 3.6, 0.0, 0.0, "can" to 330, "bottle" to 650, aliases = "lager",
            note = "Most calories are from alcohol, which isn't counted in protein, carbs or fat."),
        d("wine", "Wine", 85, 0.1, 2.6, 0.0, 0.0, "glass" to 150, aliases = "red white",
            note = "Most calories are from alcohol, which isn't counted in protein, carbs or fat."),
        d("spirits", "Spirits (whisky, rum, vodka)", 231, 0.0, 0.0, 0.0, 0.0, "peg" to 30, aliases = "whiskey rum vodka gin",
            note = "Peg = 30 ml (a large peg is 2). Calories are all from alcohol."),
    )

    private val other = listOf(
        f("oil", "Cooking oil", C.OTHER, 884, 0.0, 0.0, 100.0, 0.0, "tsp" to 4.5, "tbsp" to 13.5,
            aliases = "tel refined mustard groundnut sunflower olive"),
        f("pickle", "Pickle (achar)", C.OTHER, 200, 1.5, 8.0, 18.0, 2.0, "tsp" to 8, "tbsp" to 15, aliases = "achaar loncha uppinakayi"),
        f("green_chutney", "Green chutney", C.OTHER, 55, 2.5, 9.0, 1.2, 4.0, "tbsp" to 15, aliases = "mint coriander pudina dhaniya"),
    )
}
