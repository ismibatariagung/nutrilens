package com.nutrilens.app.ui.main

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.lifecycle.lifecycleScope
import com.google.android.gms.common.util.CollectionUtils.mapOf
import com.nutrilens.app.R
import com.nutrilens.app.network.ApiClient
import com.nutrilens.app.notifications.MealReminderScheduler
import com.nutrilens.app.ui.chat.ChatFragment
import com.nutrilens.app.ui.history.HistoryFragment
import com.nutrilens.app.ui.home.HomeFragment
import com.nutrilens.app.ui.profile.ProfileFragment
import com.nutrilens.app.ui.scan.ScanMode
import com.nutrilens.app.ui.scan.ScanModeFragment
import com.nutrilens.app.ui.scan.ScanResultFragment
import com.nutrilens.app.ui.sensor.SensorFragment
import kotlinx.coroutines.launch

/**
 * MainActivity.kt - satu Activity yang menampung 4 tab utama (Home,
 * History, Device, Profile) sebagai Fragment, dengan bottom nav BERSAMA
 * (partial_bottom_nav.xml) di-manage terpusat di sini SATU KALI - bukan
 * di-setup ulang di 4 tempat berbeda seperti sebelumnya.
 *
 * Pindah antar tab TIDAK PAKAI Intent/startActivity lagi (beda dari versi
 * lama di mana tiap tab adalah Activity sendiri yang saling startActivity)
 * - cukup FragmentTransaction show/hide. Fragment yang sudah pernah dibuka
 * TETAP hidup (di-hide, bukan di-destroy) selama Activity ini hidup, jadi
 * state tiap tab (scroll position, filter yang lagi dipilih, dst) tidak
 * hilang saat pindah-pindah tab.
 *
 * Tab yang lagi aktif ditandai warna hijau tua + teks bold ("tershowup"
 * seperti yang diminta); tab lain abu-abu netral - lihat highlightTab().
 *
 * ALUR SCAN (Agustus 2026): dulu tombol Scan (tengah, mengambang) SENGAJA
 * PAKAI Intent ke ScanModeActivity karena dianggap "alur terpisah" yang
 * wajar sebagai Activity/task baru. SEKARANG alur Scan (pilih mode -> foto
 * -> konfirmasi -> hasil) JUGA jadi Fragment yang di-host di sini, di
 * scanContainer (lihat activity_main.xml) - SATU Activity/Intent yang sama
 * dengan 4 tab lain, TIDAK ada startActivity/Intent baru lagi untuk Scan.
 *
 * scanContainer sengaja dibuat FrameLayout TERPISAH yang menumpuk DI ATAS
 * fragmentContainer (bukan container yang sama) - supaya replace() di
 * dalam alur Scan (ScanMode -> Camera -> Confirm -> Result) tidak ikut
 * menghapus fragment tab yang sedang di-hide di fragmentContainer. Fragment
 * tab yang aktif TIDAK disentuh sama sekali selama Scan berlangsung -
 * begitu scanContainer disembunyikan lagi, tab itu langsung kelihatan
 * persis seperti sebelumnya (state tidak hilang).
 *
 * ==== TAMBAHAN (Chatbot Interaktif - September 2026) ====
 * Tab CHAT ditambahkan ke enum Tab & di-host di fragmentContainer PERSIS
 * seperti 4 tab lain (pakai showTab/goToTab yang sudah ada, tidak ada
 * mekanisme baru) - TAPI SENGAJA TIDAK ditaruh di baris bottom nav
 * (partial_bottom_nav.xml tidak disentuh sama sekali, supaya layout 4
 * ikon + tombol Scan mengambang yang sudah ada tidak perlu dirombak) -
 * dibuka lewat tombol bulat mengambang terpisah (fabChat, lihat
 * activity_main.xml) di pojok kanan bawah.
 *
 * openScanResultForChat() dipakai ChatFragment saat pengguna menekan "Buka
 * Hasil Scan" pada foto yang dikirim lewat chat - MEREPLIKASI PERSIS alur
 * Scan biasa (add ScanModeFragment sebagai root "scan_root" lalu push
 * ScanResultFragment di atasnya lewat pushScanScreen() yang sudah ada)
 * supaya SELURUH tombol/navigasi di ScanResultFragment (ivBack, btnTutup,
 * submitToFoodDiary->exitScanFlowToTab) tetap berfungsi PERSIS SAMA tanpa
 * perlu mengubah satu baris pun kode ScanModeFragment/ScanResultFragment.
 */
class MainActivity : AppCompatActivity() {

    enum class Tab { HOME, HISTORY, DEVICE, PROFILE, CHAT }

    private var activeTab: Tab? = null
    private lateinit var scanContainer: View
    private lateinit var bottomNavRoot: View
    private lateinit var fabChat: View
    private lateinit var tvMascotBubble: TextView
    private val hideMascotBubbleRunnable = Runnable {
        if (::tvMascotBubble.isInitialized) tvMascotBubble.visibility = View.GONE
    }

    // TAMBAHAN - izin notifikasi (Android 13+/API 33 mewajibkan izin runtime
    // POST_NOTIFICATIONS, tanpa ini notifikasi pengingat jadwal makan tidak
    // akan pernah muncul di HP dengan versi itu). Hasil izin TIDAK
    // mempengaruhi apapun selain notifikasi - kalau ditolak, fitur lain
    // (chat, scan, dst) tetap berjalan normal.
    private val notificationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* no-op baik diterima maupun ditolak */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.nutrilens.app.util.InsetUtils.setupEdgeToEdge(this)
        setContentView(R.layout.activity_main)

        scanContainer = findViewById(R.id.scanContainer)
        bottomNavRoot = findViewById(R.id.bottomNavRoot)
        // WAJIB - lihat catatan panjang di InsetUtils.applyNavigationBarBottomPadding().
        // Tanpa ini, bottom nav (+ tombol Scan mengambang) ketutup navigation
        // bar sistem di HP yang masih pakai navigasi 3-tombol klasik.
        com.nutrilens.app.util.InsetUtils.applyNavigationBarBottomPadding(bottomNavRoot)

        findViewById<View>(R.id.navHome).setOnClickListener { goToTab(Tab.HOME) }
        findViewById<View>(R.id.navHistory).setOnClickListener { goToTab(Tab.HISTORY) }
        findViewById<View>(R.id.navDevice).setOnClickListener { goToTab(Tab.DEVICE) }
        findViewById<View>(R.id.navProfile).setOnClickListener { goToTab(Tab.PROFILE) }
        findViewById<View>(R.id.navScan).setOnClickListener { startScanFlow() }
        // TAMBAHAN - tombol chat mengambang (lihat catatan di atas class ini).
        fabChat = findViewById(R.id.fabChat)
        fabChat.setOnClickListener { goToTab(Tab.CHAT) }
        tvMascotBubble = findViewById(R.id.tvMascotBubble)
        tvMascotBubble.setOnClickListener { goToTab(Tab.CHAT) }

        // Begitu SELURUH back stack alur Scan sudah kepop (baik lewat tombol
        // Back sistem satu-satu, maupun lewat popBackStackImmediate di
        // goToTab()/exitScanFlowToTab()) - sembunyikan scanContainer supaya
        // tab yang tidak pernah disentuh di baliknya kelihatan lagi. Nav bar
        // juga dipaksa VISIBLE lagi di sini sebagai jaring pengaman - kalau
        // user keluar dari ScanCameraFragment lewat tombol Back sistem
        // (bukan tombol UI biasa), onPause() Fragment itu SEHARUSNYA sudah
        // memanggil setBottomNavVisible(true), tapi baris ini menjamin nav
        // tidak pernah "nyangkut" tersembunyi kalau ada race/urutan lifecycle
        // yang meleset.
        supportFragmentManager.addOnBackStackChangedListener {
            if (supportFragmentManager.backStackEntryCount == 0) {
                scanContainer.visibility = View.GONE
                // TAMBAHAN - kalau tab yang aktif DI BALIK alur Scan ini
                // adalah Chat (lihat openScanResultForChat()), nav & fabChat
                // TETAP disembunyikan (bukan dipaksa balik VISIBLE) - lihat
                // catatan panjang di updateChromeForChat().
                bottomNavRoot.visibility = if (activeTab == Tab.CHAT) View.GONE else View.VISIBLE
                refreshFabChatVisibility()
            }
        }

        val initialTab = tabFromIntent(intent) ?: Tab.HOME
        showTab(initialTab)

        // ==== TAMBAHAN - Notifikasi Pengingat Jadwal Makan ====
        // MainActivity cuma dimasuki setelah login berhasil (lihat
        // SplashActivity/LoginActivity) - titik ini aman untuk minta izin
        // notifikasi & menjadwalkan alarm pengingat, tanpa menyentuh alur
        // login/splash yang sudah ada sama sekali.
        requestNotificationPermissionIfNeeded()
        MealReminderScheduler.ensureScheduled(this)
        requestIgnoreBatteryOptimizationIfNeeded()
        requestExactAlarmPermissionIfNeeded()
    }

    /**
     * requestExactAlarmPermissionIfNeeded() - TAMBAHAN. Izin
     * SCHEDULE_EXACT_ALARM WAJIB supaya MealReminderScheduler bisa pakai
     * setAlarmClock() (lihat catatan panjang di sana) - tanpa ini,
     * pengingat jadwal makan tetap jalan tapi jadi alarm TIDAK presisi
     * (bisa meleset/ditunda sistem). Ditanyakan SEKALI SAJA seumur
     * aplikasi (lihat MealReminderPrefs.hasAskedExactAlarmPermission()).
     */
    private fun requestExactAlarmPermissionIfNeeded() {
        val prefs = com.nutrilens.app.notifications.MealReminderPrefs(this)
        if (prefs.hasAskedExactAlarmPermission()) return
        if (com.nutrilens.app.notifications.ExactAlarmPermissionHelper.canSchedule(this)) {
            prefs.markAskedExactAlarmPermission()
            return
        }

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Izinkan Alarm & Pengingat")
            .setMessage("Supaya pengingat jadwal makan berbunyi TEPAT WAKTU (bukan hanya sekitar-sekitar jamnya), izinkan NutriLens menjadwalkan alarm presisi lewat Pengaturan > Alarm & pengingat.")
            .setPositiveButton("Izinkan") { _, _ ->
                com.nutrilens.app.notifications.ExactAlarmPermissionHelper.requestPermission(this)
                prefs.markAskedExactAlarmPermission()
            }
            .setNegativeButton("Nanti Saja") { _, _ -> prefs.markAskedExactAlarmPermission() }
            .setCancelable(false)
            .show()
    }

    /**
     * requestIgnoreBatteryOptimizationIfNeeded() - TAMBAHAN, pelengkap
     * setAlarmClock() di MealReminderScheduler.kt. Ditanyakan SEKALI SAJA
     * seumur aplikasi (lihat MealReminderPrefs.hasAskedBatteryOptimization())
     * - dialog sistem singkat menjelaskan alasannya dulu (bukan langsung
     * lempar ke Settings tanpa konteks) supaya tidak terasa tiba-tiba/
     * mengganggu di kesan pertama pakai app.
     */
    private fun requestIgnoreBatteryOptimizationIfNeeded() {
        val prefs = com.nutrilens.app.notifications.MealReminderPrefs(this)
        if (prefs.hasAskedBatteryOptimization()) return
        if (com.nutrilens.app.notifications.BatteryOptimizationHelper.isIgnoringBatteryOptimizations(this)) {
            prefs.markAskedBatteryOptimization()
            return
        }

        androidx.appcompat.app.AlertDialog.Builder(this)
            .setTitle("Izinkan Notifikasi Pengingat Berjalan di Latar Belakang")
            .setMessage("Supaya pengingat jadwal makan tetap muncul tepat waktu walau aplikasi sudah ditutup, izinkan NutriLens dikecualikan dari optimasi baterai HP kamu.")
            .setPositiveButton("Izinkan") { _, _ ->
                com.nutrilens.app.notifications.BatteryOptimizationHelper.requestIgnoreBatteryOptimizations(this)
                prefs.markAskedBatteryOptimization()
            }
            .setNegativeButton("Nanti Saja") { _, _ -> prefs.markAskedBatteryOptimization() }
            .setCancelable(false)
            .show()
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        if (!granted) {
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        tabFromIntent(intent)?.let { goToTab(it) }
    }

    private fun tabFromIntent(intent: Intent): Tab? =
        intent.getStringExtra(EXTRA_TAB)?.let { name -> runCatching { Tab.valueOf(name) }.getOrNull() }

    private fun showTab(tab: Tab) {
        if (tab == activeTab) return // sudah di tab ini, tidak perlu apa-apa

        val fm = supportFragmentManager
        val transaction = fm.beginTransaction()

        activeTab?.let { fm.findFragmentByTag(it.name)?.let { f -> transaction.hide(f) } }

        val tag = tab.name
        val target = fm.findFragmentByTag(tag) ?: newFragmentFor(tab).also {
            transaction.add(R.id.fragmentContainer, it, tag)
        }
        if (fm.findFragmentByTag(tag) != null) {
            transaction.show(target)
        }
        transaction.commitNowAllowingStateLoss()

        activeTab = tab
        highlightTab(tab)
        updateChromeForChat(tab)
    }

    /**
     * updateChromeForChat() - TAMBAHAN: begitu tab Chat aktif, bottom nav
     * DAN fabChat disembunyikan sekaligus - keduanya sebelumnya tumpang
     * tindih dengan bar input & bubble pesan di ChatFragment (bottomNavRoot
     * menutupi bar input, fabChat menutupi bubble paling bawah). Dipanggil
     * setiap kali tab berpindah (showTab()) - untuk 4 tab lain nav & fabChat
     * kembali normal (VISIBLE), KECUALI sedang di tengah alur Scan
     * (scanContainer visible) yang punya aturan visibility sendiri
     * per-layar (lihat setBottomNavVisible() & refreshFabChatVisibility()).
     */
    private fun updateChromeForChat(tab: Tab) {
        val scanFlowActive = scanContainer.visibility == View.VISIBLE
        if (!scanFlowActive) {
            bottomNavRoot.visibility = if (tab == Tab.CHAT) View.GONE else View.VISIBLE
        }
        refreshFabChatVisibility()
        // TAMBAHAN - maskot "selalu bertanya": setiap kali mendarat di salah
        // satu dari 4 tab utama (BUKAN saat masuk tab Chat sendiri, dan
        // BUKAN saat alur Scan aktif - keduanya sudah menyembunyikan
        // fabChat lewat refreshFabChatVisibility() di atas), minta sapaan
        // singkat baru dari server untuk ditampilkan di balon dekat maskot.
        if (tab != Tab.CHAT && !scanFlowActive) {
            fetchMascotBubble()
        }
    }

    /** refreshFabChatVisibility() - fabChat disembunyikan selama alur Scan
     *  aktif (dulu ikut "mengambang" di atas layar Kamera/Hasil Scan karena
     *  z-order-nya di atas scanContainer - lihat activity_main.xml) ATAU
     *  selagi tab Chat sendiri yang aktif (lihat updateChromeForChat()).
     *  Balon mascot (tvMascotBubble) ikut disembunyikan bersamaan - tidak
     *  masuk akal ada balon "berbicara" nempel di maskot yang sendirinya
     *  tidak kelihatan. */
    private fun refreshFabChatVisibility() {
        val scanFlowActive = supportFragmentManager.backStackEntryCount > 0
        val hide = scanFlowActive || activeTab == Tab.CHAT
        fabChat.visibility = if (hide) View.GONE else View.VISIBLE
        if (hide) {
            tvMascotBubble.visibility = View.GONE
            tvMascotBubble.removeCallbacks(hideMascotBubbleRunnable)
        }
    }

    /**
     * fetchMascotBubble() - TAMBAHAN, inilah yang membuat maskot mengambang
     * (fabChat, di LUAR halaman Chat) terasa "selalu bertanya" - mengambil
     * satu kalimat pendek proaktif dari endpoint YANG SAMA dipakai sapaan
     * di halaman Chat (api/chat/greeting.php, sudah dibuat ephemeral &
     * selalu baru tiap dipanggil - lihat ChatFragment.checkProactiveGreeting()
     * untuk desain yang sama), lalu ditampilkan sebentar di tvMascotBubble.
     * Gagal (offline/timeout) DIAMKAN SAJA - balon ini murni hiasan
     * interaktif, bukan bagian kritikal yang boleh mengganggu dengan
     * Toast error kalau gagal.
     */
    private fun fetchMascotBubble() {
        lifecycleScope.launch {
            try {
                val response = ApiClient.chatApi.getGreeting()
                if (response.isSuccessful) {
                    val text = response.body()?.greeting?.message_text
                    // Cek fabChat masih VISIBLE - mencegah balon nyelonong
                    // tampil kalau selama request berjalan pengguna sudah
                    // keburu pindah ke tab Chat/mulai Scan.
                    if (!text.isNullOrBlank() && fabChat.visibility == View.VISIBLE) {
                        showMascotBubble(text)
                    }
                }
            } catch (e: Exception) {
                // diamkan - lihat catatan di atas
            }
        }
    }

    private fun showMascotBubble(text: String) {
        tvMascotBubble.text = text
        tvMascotBubble.visibility = View.VISIBLE
        tvMascotBubble.removeCallbacks(hideMascotBubbleRunnable)
        tvMascotBubble.postDelayed(hideMascotBubbleRunnable, 8000)
    }

    /** goToTab() - dipakai bottom nav (Home/History/Device/Profile) & tombol Chat
     *  mengambang. Kalau lagi di tengah alur Scan, keluar dulu dari alur itu (pop
     *  SELURUH back stack-nya sekaligus) baru pindah tab - supaya tidak ada layar
     *  Scan yang "nyangkut" di belakang tab baru. */
    private fun goToTab(tab: Tab) {
        clearScanFlowBackStack()
        showTab(tab)
    }

    private fun newFragmentFor(tab: Tab) = when (tab) {
        Tab.HOME -> HomeFragment()
        Tab.HISTORY -> HistoryFragment()
        Tab.DEVICE -> SensorFragment()
        Tab.PROFILE -> ProfileFragment()
        Tab.CHAT -> ChatFragment()
    }

    /** Tab aktif -> ikon+teks hijau tua & bold. Tab lain -> abu-abu, normal.
     *  Inilah yang membuat "tombol home tershowup" ketika di Home, dst.
     *  Tab.CHAT SENGAJA tidak punya entri di sini (tidak ada ikonnya di
     *  bottom nav) - hasilnya semua ikon 4 tab lain otomatis balik netral
     *  begitu pindah ke Chat, karena tidak ada t==tab yang cocok. */
    private fun highlightTab(tab: Tab) {
        val idForTab = mapOf(
            Tab.HOME to R.id.navHome,
            Tab.HISTORY to R.id.navHistory,
            Tab.DEVICE to R.id.navDevice,
            Tab.PROFILE to R.id.navProfile
        )
        idForTab.forEach { (t, viewId) ->
            val item = findViewById<LinearLayout>(viewId)
            val icon = item.getChildAt(0) as? ImageView
            val label = item.getChildAt(1) as? TextView
            val active = t == tab
            val color = ContextCompat.getColor(this, if (active) R.color.hijau_tua else R.color.abu_teks)
            icon?.setColorFilter(color)
            label?.setTextColor(color)
            label?.setTypeface(label?.typeface, if (active) Typeface.BOLD else Typeface.NORMAL)
        }
    }

    /** Dipanggil dari dalam Fragment tab (mis. HomeFragment -> "Lihat Semua"
     *  ke History, atau ProfileFragment setelah logout) untuk pindah tab
     *  TANPA startActivity baru. */
    fun switchToTab(tab: Tab) = goToTab(tab)

    /** setBottomNavVisible() - dipanggil KHUSUS oleh ScanCameraFragment
     *  (bukan ScanModeFragment/Confirm/Result) supaya area pratinjau kamera
     *  dapat ruang PENUH sampai ke tepi bawah layar tanpa nav bar ikut
     *  nempel/kepotong di bawahnya - beda dari layar lain di alur Scan yang
     *  memang sengaja TETAP menampilkan nav (masih satu Activity/tab yang
     *  sama, bukan alur terpisah). ScanCameraFragment WAJIB panggil
     *  setBottomNavVisible(true) lagi begitu dia tidak lagi jadi layar
     *  teratas (onPause) - lihat ScanCameraFragment.kt. */
    fun setBottomNavVisible(visible: Boolean) {
        bottomNavRoot.visibility = if (visible) View.VISIBLE else View.GONE
    }

    /** startScanFlow() - dipanggil saat tombol Scan (tengah, mengambang)
     *  ditekan. Tampilkan scanContainer, lalu tambahkan ScanModeFragment
     *  sebagai layar pertama alur Scan, ditandai back stack "scan_root". */
    private fun startScanFlow() {
        if (supportFragmentManager.findFragmentByTag(SCAN_ROOT_TAG) != null) return
        scanContainer.visibility = View.VISIBLE
        refreshFabChatVisibility()
        supportFragmentManager.beginTransaction()
            .add(R.id.scanContainer, ScanModeFragment(), SCAN_ROOT_TAG)
            .addToBackStack(SCAN_ROOT_TAG)
            .commit()
    }

    /** pushScanScreen() - dipanggil dari layar-layar di dalam alur Scan
     *  (ScanModeFragment/ScanCameraFragment/dst) untuk pindah ke layar
     *  berikutnya. Selalu replace() di scanContainer SAJA (bukan
     *  fragmentContainer) supaya fragment tab yang di-hide tidak ikut
     *  terhapus - lihat catatan panjang di atas class ini. */
    fun pushScanScreen(fragment: Fragment) {
        supportFragmentManager.beginTransaction()
            .replace(R.id.scanContainer, fragment)
            .addToBackStack(null)
            .commit()
    }

    /** exitScanFlowToTab() - dipakai setelah berhasil simpan ke Food Diary
     *  (ScanResultFragment) - keluar dari SELURUH alur Scan sekaligus lalu
     *  langsung pindah ke tab tertentu (biasanya Home). */
    fun exitScanFlowToTab(tab: Tab) {
        clearScanFlowBackStack()
        showTab(tab)
        // showTab() sengaja no-op kalau tab tujuan == activeTab (lihat
        // komentar di dalamnya) - tapi HomeFragment TIDAK PERNAH di-hide
        // selama alur Scan berlangsung (Scan pakai scanContainer terpisah,
        // lihat catatan panjang di atas class ini), jadi kalau user mulai
        // scan dari tab Home lalu balik ke Home lagi, tidak ada
        // hide()/show() yang terjadi -> onHiddenChanged() di HomeFragment
        // tidak terpicu -> dashboard & Food Diary tidak ke-refresh sampai
        // user sempat pindah tab lain dulu baru balik (baru situ showTab
        // benar-benar jalan hide/show). Paksa refresh manual di sini
        // supaya entry baru & batas GGL langsung update tanpa syarat
        // pindah tab dulu.
        if (tab == Tab.HOME) {
            refreshHomeDashboard()
        }
    }

    /** refreshHomeDashboard() - paksa HomeFragment muat ulang dashboard
     *  (batas harian, sisa GGL, banner, daftar Food Diary hari ini) TANPA
     *  syarat user harus pindah tab dulu. Dipakai di titik mana pun yang
     *  mengubah data yang dashboard itu bergantung padanya: submit Food
     *  Diary (exitScanFlowToTab() di atas), simpan profil kesehatan
     *  (ProfileFragment - riwayat diabetes/hipertensi/kolesterol ikut
     *  menentukan batas harian di daily_limit.php), dan hasil pengukuran
     *  sensor baru (SensorFragment, lewat activity result dari
     *  SensorMeasureActivity). Aman dipanggil kapan pun HomeFragment ada
     *  di back stack, baik sedang tampil maupun di-hide (refreshDashboard()
     *  sendiri sudah cek `view == null`). */
    fun refreshHomeDashboard() {
        (supportFragmentManager.findFragmentByTag(Tab.HOME.name) as? HomeFragment)?.refreshDashboard()
    }

    /** isScanFlowActive() - true selama scanContainer sedang menumpuk di
     *  atas fragmentContainer (ada isi back stack alur Scan). Dipakai
     *  fragment tab (mis. HomeFragment.onResume(), lihat catatan di sana)
     *  untuk membedakan "Activity ini resume" vs "tab ini yang benar-benar
     *  kelihatan di layar" - dua hal itu TIDAK selalu sama karena alur
     *  Scan bisa membuat Activity pause/resume (mis. buka gallery picker
     *  sistem) tanpa tab di baliknya benar-benar berganti. */
    fun isScanFlowActive(): Boolean = supportFragmentManager.backStackEntryCount > 0

    /** returnToScanMode() - dipakai tombol "Tutup" di ScanResultFragment
     *  (user batal simpan ke Food Diary, tapi TETAP mau lanjut scan lagi,
     *  bukan keluar dari alur Scan). popBackStack(SCAN_ROOT_TAG, 0) pop
     *  semua layar DI ATAS ScanModeFragment sekaligus (Result, Confirm,
     *  Camera - berapa pun tumpukannya) tanpa ikut menghapus
     *  ScanModeFragment itu sendiri (flag 0 = non-inclusive) - beda dari
     *  clearScanFlowBackStack() yang pop SAMPAI HABIS termasuk
     *  ScanModeFragment (dipakai exitScanFlowToTab() saat benar-benar
     *  keluar ke tab lain). */
    fun returnToScanMode() {
        supportFragmentManager.popBackStack(SCAN_ROOT_TAG, 0)
    }

    /**
     * openScanResultForChat() - TAMBAHAN dipanggil ChatFragment ketika
     * pengguna menekan tombol "Buka Hasil Scan" pada balasan chatbot atas
     * foto yang di-upload. MEREPLIKASI PERSIS struktur back stack alur
     * Scan biasa (root "scan_root" + pushScanScreen()) supaya ivBack,
     * btnTutup (returnToScanMode()), dan submitToFoodDiary()
     * (exitScanFlowToTab()) di ScanResultFragment tetap berfungsi tanpa
     * perubahan apapun pada file itu - satu-satunya beda dengan alur Scan
     * biasa adalah ScanModeFragment/ScanCameraFragment dilewati (mode
     * sudah diketahui dari klasifikasi chatbot, foto sudah ada).
     */
    fun openScanResultForChat(imagePath: String, mode: ScanMode) {
        if (supportFragmentManager.findFragmentByTag(SCAN_ROOT_TAG) != null) return
        scanContainer.visibility = View.VISIBLE
        refreshFabChatVisibility()
        supportFragmentManager.beginTransaction()
            .add(R.id.scanContainer, ScanModeFragment(), SCAN_ROOT_TAG)
            .addToBackStack(SCAN_ROOT_TAG)
            .commit()
        pushScanScreen(ScanResultFragment.newInstance(imagePath, mode, null))
    }

    private fun clearScanFlowBackStack() {
        if (supportFragmentManager.backStackEntryCount > 0) {
            supportFragmentManager.popBackStackImmediate(null, FragmentManager.POP_BACK_STACK_INCLUSIVE)
        }
        // Nav bar dipaksa tampil lagi DI SINI - satu titik terpusat,
        // dipanggil baik dari goToTab() (pindah tab manual lewat bottom
        // nav) maupun exitScanFlowToTab() (keluar setelah simpan Food
        // Diary berhasil). Diperlukan karena layar terakhir di alur Scan
        // yang tadi aktif (Camera/Confirm/Result) semuanya sengaja
        // menyembunyikan nav lewat onViewCreated() masing-masing TANPA
        // mengembalikannya lagi di onDestroyView() (lihat catatan di
        // ScanCameraFragment) - jadi begitu SELURUH back stack Scan
        // kepop habis (bukan cuma pindah antar-layar di dalam alur
        // Scan), tidak ada fragment tab manapun yang otomatis
        // menyalakannya balik.
        setBottomNavVisible(true)
    }

    companion object {
        const val EXTRA_TAB = "extra_tab"
        private const val SCAN_ROOT_TAG = "scan_root"

        /** Dipakai dari luar (Splash/Login/hasil scan/dst) untuk masuk ke
         *  MainActivity langsung pada tab tertentu, dengan stack task
         *  dibersihkan (menggantikan pola lama startActivity(HomeActivity)
         *  + FLAG_ACTIVITY_CLEAR_TOP). */
        fun newIntent(context: Context, tab: Tab = Tab.HOME): Intent {
            return Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_TAB, tab.name)
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_NEW_TASK
            }
        }
    }
}