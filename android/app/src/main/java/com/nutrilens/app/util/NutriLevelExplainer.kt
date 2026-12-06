package com.nutrilens.app.util

import com.google.android.gms.common.util.CollectionUtils.mapOf
import java.util.Collections.emptyList

/**
 * NutriLevelExplainer.kt
 *
 * Satu tempat untuk teks penjelasan Nutri-Level (A/B/C/D).
 *
 * Digunakan bersama oleh:
 * - ScanResultFragment
 * - FoodDiaryDetailActivity
 *
 * ATURAN:
 *
 * 1. NON-KEMASAN
 *    Menggunakan aturan Kepmenkes / worst-wins.
 *    Grade akhir = grade TERTINGGI dari Gula, Garam, dan Lemak Jenuh.
 *
 *    Contoh:
 *    Gula A + Garam B + Lemak C = Level C
 *
 *    Nutrisi yang memiliki grade tertinggi disebut sebagai nutrisi
 *    penentu level.
 *
 *
 * 2. KEMASAN
 *    Menggunakan aturan BPOM / best-wins.
 *    Grade akhir = grade TERENDAH dari Gula, Garam, dan Lemak.
 *
 *    Contoh:
 *    Gula A + Garam B + Lemak D = Level A
 *
 *    Nutrisi yang memiliki grade terendah disebut sebagai nutrisi
 *    penentu level.
 *
 *    Karena grade kemasan menggunakan level TERENDAH, masih mungkin
 *    terdapat nutrisi lain dengan level lebih tinggi.
 *
 *    Contoh:
 *    Gula A + Garam A + Lemak D = Level A
 *
 *    Maka narasi harus menjelaskan:
 *    - Gula dan Garam merupakan nutrisi dengan level terendah
 *    - Lemak justru memiliki level lebih tinggi (C/D)
 *
 *    Jika:
 *    Gula A + Garam A + Lemak A = Level A
 *
 *    Tidak perlu kalimat "Namun..." karena semua nutrisi berada pada
 *    level yang sama.
 *
 *    PENTING - kalimat "Namun..." HANYA muncul kalau ada nutrisi lain
 *    yang levelnya C atau D. Kalau nutrisi lain cuma sampai level B
 *    (belum C/D), TIDAK perlu kalimat "Namun...", cukup kalimat
 *    "Level A: Menunjukkan ... pada level terendah" saja.
 *
 *    Contoh:
 *    Gula A + Garam B + Lemak B = Level A
 *    -> TIDAK ada "Namun..." (Garam & Lemak baru sampai B, belum C/D)
 *
 *    Gula A + Garam B + Lemak D = Level A
 *    -> ADA "Namun..." untuk Lemak (karena Lemak sudah level D)
 *
 *    highestNutrients yang dikirim ke explainPackaged() karena itu
 *    HARUS sudah difilter oleh caller: hanya nutrisi yang (1) gradenya
 *    C atau D, DAN (2) level-nya lebih tinggi/parah daripada grade
 *    akhir (lihat ScanResultFragment.fetchNutriLevelAndShow()). BUKAN
 *    sekadar "nutrisi dengan level tertinggi di antara ketiganya", dan
 *    BUKAN sekadar "gradenya C/D" tanpa dibandingkan ke grade akhir -
 *    kalau grade akhir sudah D, nutrisi lain yang cuma C tidak boleh
 *    ikut disebut (C lebih rendah/lebih baik dari D).
 */
object NutriLevelExplainer {

    // ============================================================
    // LABEL NUTRISI
    // ============================================================

    private val NUTRIENT_LABEL = mapOf(
        "gula_g" to "Gula",
        "garam_g" to "Garam",

        // Non-kemasan / Kepmenkes
        "lemak_jenuh_g" to "Lemak Jenuh",

        // Kemasan / BPOM
        "lemak_total_g" to "Lemak",

        // Kompatibilitas dengan data Food Diary lama
        "lemak_g" to "Lemak"
    )


    // ============================================================
    // UTILITAS
    // ============================================================

    /**
     * Mengubah list nama menjadi kalimat natural:
     *
     * ["Gula"]
     * -> "Gula"
     *
     * ["Gula", "Garam"]
     * -> "Gula dan Garam"
     *
     * ["Gula", "Garam", "Lemak"]
     * -> "Gula, Garam, dan Lemak"
     */
    private fun joinNatural(names: List<String>): String {
        return when (names.size) {
            0 -> ""
            1 -> names[0]
            2 -> "${names[0]} dan ${names[1]}"
            else -> {
                names.dropLast(1).joinToString(", ") +
                        ", dan " +
                        names.last()
            }
        }
    }


    /**
     * Mengubah nutrient key menjadi label yang dapat dibaca user.
     *
     * Nutrisi yang tidak dikenal akan diabaikan.
     */
    private fun nutrientNames(keys: List<String>): List<String> {
        return keys
            .mapNotNull { NUTRIENT_LABEL[it] }
            .distinct()
    }


    // ============================================================
    // NON-KEMASAN
    // ============================================================

    /**
     * Penjelasan Nutri-Level untuk makanan NON-KEMASAN.
     *
     * Aturan:
     * Grade akhir = level TERTINGGI.
     *
     * Karena itu worstNutrients merupakan nutrisi yang memiliki
     * level sama dengan grade akhir dan menjadi pendorong level.
     */
    fun explainNonPackaged(
        grade: String?,
        worstNutrients: List<String>
    ): String {

        val names = nutrientNames(worstNutrients)

        val on = if (names.isNotEmpty()) {
            " pada ${joinNatural(names)}"
        } else {
            ""
        }

        return when (grade?.uppercase()) {

            "A" ->
                "LEVEL A: Menandakan porsi makanan ini memiliki " +
                        "kontribusi GGL yang rendah terhadap batas konsumsi harian, " +
                        "sehingga masih relatif aman untuk dikonsumsi."

            "B" ->
                "LEVEL B: Menandakan porsi makanan ini memiliki " +
                        "kontribusi GGL yang sedang$on terhadap batas konsumsi harian, " +
                        "sehingga jumlah konsumsi tetap perlu diperhatikan."

            "C" ->
                "LEVEL C: Menandakan porsi makanan ini memiliki " +
                        "kontribusi GGL yang tinggi$on terhadap batas konsumsi harian, " +
                        "sehingga porsi dan konsumsi makanan berikutnya perlu lebih diperhatikan."

            "D" ->
                "LEVEL D: Menandakan porsi makanan ini memberikan " +
                        "kontribusi GGL yang sangat tinggi$on terhadap batas konsumsi harian, " +
                        "sehingga konsumsi berikutnya perlu lebih dibatasi."

            else -> ""
        }
    }


    // ============================================================
    // KEMASAN
    // ============================================================

    /**
     * Penjelasan Nutri-Level untuk makanan/minuman KEMASAN.
     *
     * Aturan BPOM:
     *
     * Grade akhir = LEVEL TERENDAH.
     *
     * worstNutrients:
     *     Nutrisi yang memiliki level terendah.
     *
     * highestNutrients:
     *     Nutrisi yang gradenya C atau D (bukan sekadar "level tertinggi
     *     di antara ketiganya" - lihat catatan di kepala file). Kalau
     *     nutrisi lain cuma sampai B, list ini harus dikirim KOSONG oleh
     *     caller supaya kalimat "Namun..." tidak muncul.
     *
     * Contoh 1:
     *
     * Gula A
     * Garam A
     * Lemak A
     *
     * Grade = A
     *
     * worstNutrients  = [Gula, Garam, Lemak]
     * highestNutrients = [Gula, Garam, Lemak]
     *
     * Tidak ada "Namun".
     *
     *
     * Contoh 1b (A + B, belum ada C/D):
     *
     * Gula A
     * Garam B
     * Lemak B
     *
     * Grade = A
     *
     * worstNutrients  = [Gula]
     * highestNutrients = [] (Garam & Lemak baru B, belum C/D)
     *
     * Tidak ada "Namun" - cukup "Level A: Menunjukkan ... pada level
     * terendah".
     *
     *
     * Contoh 2:
     *
     * Gula A
     * Garam A
     * Lemak D
     *
     * Grade = A
     *
     * worstNutrients  = [Gula, Garam]
     * highestNutrients = [Lemak]
     *
     * Maka muncul:
     *
     * "Namun, kandungan Lemak ... tergolong lebih tinggi..."
     *
     *
     * Contoh 3:
     *
     * Gula A
     * Garam B
     * Lemak D
     *
     * Grade = A
     *
     * worstNutrients  = [Gula]
     * highestNutrients = [Lemak]
     *
     * Maka muncul:
     *
     * "Namun, kandungan Lemak ... tergolong lebih tinggi..."
     *
     *
     * Contoh 4:
     *
     * Gula B
     * Garam B
     * Lemak D
     *
     * Grade = B
     *
     * worstNutrients  = [Gula, Garam]
     * highestNutrients = [Lemak]
     *
     * Maka muncul "Namun".
     */
    fun explainPackaged(
        grade: String?,
        worstNutrients: List<String>,
        highestNutrients: List<String> = emptyList()
    ): String {

        val normalizedGrade = grade?.uppercase()

        if (
            normalizedGrade != "A" &&
            normalizedGrade != "B" &&
            normalizedGrade != "C" &&
            normalizedGrade != "D"
        ) {
            return "Nutri-Level tidak dapat ditentukan."
        }


        // --------------------------------------------------------
        // NUTRISI PENENTU GRADE
        // --------------------------------------------------------

        val lowNames = nutrientNames(worstNutrients)

        val mention = if (lowNames.isNotEmpty()) {
            joinNatural(lowNames)
        } else {
            "Gula, Garam, dan Lemak"
        }


        // --------------------------------------------------------
        // KALIMAT UTAMA
        // --------------------------------------------------------

        val baseSentence = when (normalizedGrade) {

            "A" ->
                "Level A: Menunjukkan produk berada pada tingkat A, " +
                        "ditentukan oleh kandungan $mention yang berada pada level terendah."

            "B" ->
                "Level B: Menunjukkan produk berada pada tingkat B, " +
                        "ditentukan oleh kandungan $mention yang berada pada level terendah, " +
                        "sehingga jumlah konsumsi tetap perlu diperhatikan."

            "C" ->
                "Level C: Menunjukkan produk berada pada tingkat C, " +
                        "ditentukan oleh kandungan $mention yang berada pada level terendah, " +
                        "sehingga porsi dan konsumsi berikutnya perlu lebih diperhatikan."

            "D" ->
                "Level D: Menunjukkan produk berada pada tingkat D, " +
                        "ditentukan oleh kandungan $mention yang berada pada level terendah, " +
                        "sehingga konsumsi berikutnya perlu lebih dibatasi."

            else ->
                return "Nutri-Level tidak dapat ditentukan."
        }


        // --------------------------------------------------------
        // NUTRISI DENGAN LEVEL LEBIH TINGGI
        // --------------------------------------------------------
        //
        // highestNutrients berisi nutrisi yang memiliki level
        // tertinggi.
        //
        // Nutrisi tersebut hanya perlu disebut jika:
        //
        // highestNutrients != worstNutrients
        //
        // Dengan kata lain, terdapat nutrisi lain yang levelnya
        // lebih tinggi daripada level penentu grade.
        //
        // Contoh:
        //
        // A A A
        // low  = A A A
        // high = A A A
        //
        // -> tidak ada warning.
        //
        // A A D
        // low  = A A
        // high = D
        //
        // -> warning.
        //

        val lowKeySet = worstNutrients.toSet()

        val highNames = highestNutrients
            .filterNot { it in lowKeySet }
            .let { nutrientNames(it) }


        // --------------------------------------------------------
        // KALIMAT "NAMUN"
        // --------------------------------------------------------

        val warning = if (highNames.isNotEmpty()) {

            " Namun, kandungan ${joinNatural(highNames)} pada produk ini " +
                    "justru tergolong lebih tinggi, sehingga tetap harus dibatasi konsumsinya."

        } else {
            ""
        }


        // --------------------------------------------------------
        // HASIL AKHIR
        // --------------------------------------------------------

        return baseSentence + warning
    }


    // ============================================================
    // FUNGSI UTAMA
    // ============================================================

    /**
     * Pintu masuk tunggal untuk mendapatkan penjelasan Nutri-Level.
     *
     * isNonPackaged = true
     * -> menggunakan aturan non-kemasan.
     *
     * isNonPackaged = false
     * -> menggunakan aturan kemasan.
     */
    fun explain(
        grade: String?,
        isNonPackaged: Boolean,
        worstNutrients: List<String>,
        highestNutrients: List<String> = emptyList()
    ): String {

        return if (isNonPackaged) {

            explainNonPackaged(
                grade = grade,
                worstNutrients = worstNutrients
            )

        } else {

            explainPackaged(
                grade = grade,
                worstNutrients = worstNutrients,
                highestNutrients = highestNutrients
            )
        }
    }
}

