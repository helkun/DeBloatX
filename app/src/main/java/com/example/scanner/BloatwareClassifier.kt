package com.example.scanner

object BloatwareClassifier {

    private val vitalPackages: Map<String, String> = mapOf(
        "android" to "Kernel & framework inti Android. Wajib untuk menyalakan perangkat.",
        "com.android.systemui" to "Antarmuka sistem utama (status bar, navigasi, lock screen).",
        "com.android.settings" to "Pengaturan sistem Android. Tanpa ini konfigurasi perangkat terkunci.",
        "com.android.phone" to "Layanan telepon & modem seluler inti.",
        "com.android.providers.telephony" to "Basis data SMS, MMS, dan APN operator.",
        "com.android.providers.settings" to "Penyimpanan konfigurasi inti sistem Android.",
        "com.android.providers.contacts" to "Penyimpanan kontak sistem.",
        "com.android.providers.media" to "Indeks media & galeri sistem.",
        "com.android.providers.media.module" to "Modul MediaProvider inti Android.",
        "com.android.providers.downloads" to "Pengelola unduhan sistem.",
        "com.android.packageinstaller" to "Pemasang APK bawaan sistem.",
        "com.google.android.packageinstaller" to "Pemasang paket Google Play/Android.",
        "com.android.permissioncontroller" to "Pengelola izin aplikasi Android.",
        "com.google.android.permissioncontroller" to "Pengelola izin privasi Android.",
        "com.google.android.gms" to "Google Play Services — inti login, notifikasi, dan API aplikasi.",
        "com.google.android.gsf" to "Google Services Framework — sinkronisasi layanan Google.",
        "com.android.vending" to "Google Play Store — distribusi & pembaruan aplikasi.",
        "com.android.keychain" to "Penyimpanan sertifikat keamanan & kredensial.",
        "com.android.shell" to "Shell sistem yang digunakan oleh ADB.",
        "com.android.inputmethod.latin" to "Keyboard bawaan AOSP.",
        "com.google.android.inputmethod.latin" to "Gboard — keyboard utama perangkat.",
        "com.android.networkstack" to "Komponen jaringan Wi-Fi/Seluler inti.",
        "com.google.android.networkstack" to "Modul jaringan utama Android.",
        "com.android.webview" to "Komponen rendering web untuk banyak aplikasi.",
        "com.google.android.webview" to "Android System WebView — mesin tampilan halaman web.",
        "com.android.bluetooth" to "Stack Bluetooth sistem.",
        "com.android.nfc" to "Layanan NFC sistem.",
        "com.android.externalstorage" to "Akses penyimpanan internal & kartu SD.",
        "com.android.documentsui" to "Pemilih file bawaan sistem (SAF).",
        "com.google.android.documentsui" to "File picker inti Android.",
        "com.android.se" to "Secure Element untuk pembayaran & keamanan perangkat.",
        "com.android.server.telecom" to "Pengelola panggilan suara & Darurat.",
        "com.android.incallui" to "Layar panggilan telepon aktif.",
        "com.android.certinstaller" to "Pemasang sertifikat sistem.",
        "com.android.proxyhandler" to "Pengelola proxy jaringan sistem.",
        "com.android.wifi.resources" to "Sumber daya sistem Wi-Fi.",
        "com.android.location.fused" to "Layanan lokasi gabungan GPS & jaringan.",
        "com.google.android.ext.services" to "Ekstensi sistem inti Android.",
        "com.google.android.ext.shared" to "Library sistem bersama Android.",
        "com.miui.securitycenter" to "Pusat Keamanan MIUI/HyperOS — penghapusan berisiko bootloop.",
        "com.miui.core" to "Framework inti MIUI/HyperOS.",
        "com.samsung.android.kgclient" to "Layanan keamanan Knox/perangkat Samsung.",
        "com.oplus.securitypermission" to "Pengelola izin inti ColorOS/OxygenOS."
    )

    private val vitalPrefixes = listOf(
        "com.android.internal.",
        "com.android.providers.",
        "com.qualcomm.qti.telephony",
        "com.mediatek.ims",
        "com.android.systemui."
    )

    private val safeBloatwarePackages: Map<String, String> = mapOf(
        // Meta / Facebook preinstall stubs
        "com.facebook.services" to "Layanan latar belakang Facebook pra-instal (aman dihapus).",
        "com.facebook.system" to "Installer/stub sistem Facebook (aman dihapus).",
        "com.facebook.appmanager" to "Pengelola pembaruan aplikasi Facebook bawaan.",
        "com.facebook.katana" to "Aplikasi Facebook bawaan (bisa dipasang ulang dari Play Store).",
        "com.instagram.android" to "Instagram bawaan (opsional, bisa dipasang ulang).",

        // Xiaomi / MIUI / HyperOS bloatware & telemetry
        "com.miui.analytics" to "Telemetri & pelacakan analitik MIUI.",
        "com.miui.msa.global" to "MIUI System Ads (penayang iklan sistem).",
        "com.miui.daemon" to "Layanan pengumpulan data diagnostik MIUI.",
        "com.xiaomi.joyose" to "Layanan promo/analitik latar belakang Xiaomi.",
        "com.xiaomi.mipicks" to "GetApps — toko aplikasi duplikat Xiaomi.",
        "com.xiaomi.glgm" to "Game Center Xiaomi bawaan.",
        "com.mi.globalbrowser" to "Mi Browser (duplikat browser).",
        "com.miui.yellowpage" to "Yellow Pages / direktori iklan telepon.",
        "com.miui.bugreport" to "Pelapor bug otomatis MIUI.",
        "com.miui.videoplayer" to "Mi Video dengan konten promo.",
        "com.miui.player" to "Mi Music bawaan (bisa diganti pemutar lain).",
        "com.mi.globalminusscreen" to "App Vault / layar berita promo kiri.",
        "com.miui.hybrid" to "Quick Apps (aplikasi instan promo).",
        "com.miui.hybrid.accessory" to "Modul pendukung Quick Apps.",
        "com.xiaomi.payment" to "Mi Coin / layanan pembayaran Xiaomi.",
        "com.netflix.partner.activation" to "Stub aktivasi mitra Netflix.",
        "com.netflix.mediaclient" to "Netflix pra-instal (opsional).",
        "com.amazon.mShop.android.shopping" to "Aplikasi belanja Amazon bawaan.",
        "com.spotify.music" to "Spotify pra-instal (opsional).",
        "com.linkedin.android" to "LinkedIn pra-instal (opsional).",
        "com.tiktok.android" to "TikTok pra-instal (opsional).",
        "com.zhiliaoapp.musically" to "TikTok pra-instal (opsional).",

        // Samsung bloatware & duplicate stores
        "com.samsung.android.app.spage" to "Samsung Free / berita promo.",
        "com.samsung.android.bixby.agent" to "Asisten suara Bixby (opsional).",
        "com.samsung.android.bixby.wakeup" to "Deteksi suara bangun Bixby.",
        "com.samsung.android.app.tips" to "Tips penggunaan Samsung.",
        "com.samsung.android.kidsinstaller" to "Installer Samsung Kids.",
        "com.samsung.android.ardrawing" to "AR Doodle / efek kamera tambahan.",
        "com.samsung.android.aremoji" to "AR Emoji pra-instal.",
        "com.samsung.android.game.gamehome" to "Gaming Hub / promo game Samsung.",
        "com.samsung.android.app.watchmanagerstub" to "Stub Galaxy Wearable.",
        "com.samsung.android.scloud" to "Samsung Cloud (jika tidak digunakan).",
        "com.microsoft.skydrive" to "OneDrive bawaan.",
        "com.microsoft.office.officehubrow" to "Stub Microsoft 365 bawaan.",
        "com.microsoft.appmanager" to "Link to Windows bawaan (jika tidak dipakai).",
        "com.sec.android.app.sbrowser" to "Samsung Internet (duplikat jika memakai Chrome).",
        "com.sec.android.diagmonagent" to "Agen telemetri diagnostik Samsung.",
        "com.samsung.android.rubin.app" to "Customization Service / pelacak kebiasaan.",

        // Oppo / Realme / ColorOS bloatware
        "com.heytap.browser" to "Browser bawaan ColorOS/Realme.",
        "com.heytap.market" to "App Market duplikat Oppo/Realme.",
        "com.heytap.themestore" to "Theme Store promo.",
        "com.heytap.pictorial" to "Layar kunci majalah / Lock Screen Magazine.",
        "com.heytap.music" to "Pemutar musik bawaan dengan iklan.",
        "com.coloros.gamespace" to "Ruang game promo bawaan.",
        "com.nearme.atlas" to "Layanan rekomendasi/promo ColorOS.",
        "com.oplus.crashbox" to "Pengumpul log error/telemetri.",
        "com.opos.cs" to "Layanan iklan & rekomendasi.",

        // Vivo / iQOO bloatware
        "com.vivo.appstore" to "V-Appstore duplikat Vivo.",
        "com.vivo.browser" to "Browser bawaan Vivo.",
        "com.vivo.website" to "Portal promo Vivo.",
        "com.vivo.game" to "Game Center Vivo.",
        "com.bbk.theme" to "Toko tema Vivo.",
        "com.vivo.daemonService" to "Layanan telemetri latar belakang Vivo.",

        // Google optional / duplicate promo apps
        "com.google.android.apps.tachyon" to "Google Meet / Duo pra-instal.",
        "com.google.android.videos" to "Google TV / Play Movies.",
        "com.google.android.music" to "Play Music lawas.",
        "com.google.android.apps.magazines" to "Google News bawaan.",
        "com.google.android.apps.podcasts" to "Google Podcasts bawaan.",
        "com.google.android.feedback" to "Pengirim umpan balik error Google.",
        "com.google.android.printservice.recommendation" to "Rekomendasi layanan printer.",
        "com.google.android.apps.wellbeing" to "Digital Wellbeing (opsional).",
        "com.google.android.apps.subscriptions.red" to "Google One promo langganan.",
        "com.google.android.ar.lens" to "Google Lens standalone (opsional).",

        // Carrier & adware stubs
        "com.ironsource.appcloud.oobe" to "AppCloud installer aplikasi promo operator.",
        "com.dti.folderlauncher" to "Rekomendasi aplikasi folder promo.",
        "com.aura.oobe.solutions" to "Penginstal aplikasi sponsor saat setup."
    )

    private val safeKeywords = listOf(
        "analytics", "telemetry", "adservice", "msa.", "bugreport",
        "diagmon", "appcloud", "oobe.", "pictorial", "yellowpage",
        "facebook.services", "facebook.appmanager", "facebook.system",
        "gamecenter", "gamehome", "themestore", "mipicks", "promotional"
    )

    private val cautionPackages: Map<String, String> = mapOf(
        "com.android.chrome" to "Browser Chrome — pastikan Anda memiliki browser pengganti.",
        "com.google.android.gm" to "Gmail — pastikan akun email tidak bergantung padanya.",
        "com.google.android.youtube" to "YouTube — aman jika tidak digunakan.",
        "com.google.android.apps.maps" to "Google Maps — diperlukan oleh beberapa fitur lokasi.",
        "com.google.android.apps.photos" to "Google Photos — periksa pencadangan foto sebelum hapus.",
        "com.google.android.calendar" to "Google Calendar — opsional jika memakai kalender lain.",
        "com.android.calendar" to "Kalender bawaan sistem.",
        "com.android.calculator2" to "Kalkulator bawaan sistem.",
        "com.google.android.calculator" to "Kalkulator Google.",
        "com.android.deskclock" to "Jam & Alarm bawaan sistem.",
        "com.google.android.deskclock" to "Jam & Alarm Google.",
        "com.miui.gallery" to "Galeri MIUI — pastikan ada galeri pengganti.",
        "com.sec.android.gallery3d" to "Galeri Samsung — pastikan ada galeri pengganti.",
        "com.miui.weather2" to "Aplikasi Cuaca bawaan.",
        "com.sec.android.daemonapp" to "Widget Cuaca Samsung.",
        "com.miui.notes" to "Catatan bawaan MIUI — cadangkan catatan dulu.",
        "com.samsung.android.app.notes" to "Samsung Notes — cadangkan catatan dulu.",
        "com.miui.calculator" to "Kalkulator bawaan MIUI.",
        "com.miui.home" to "Launcher utama MIUI — wajib punya launcher pengganti sebelum hapus!",
        "com.sec.android.app.launcher" to "One UI Home — wajib punya launcher pengganti sebelum hapus!",
        "com.google.android.apps.nexuslauncher" to "Pixel Launcher — wajib punya launcher pengganti!",
        "com.google.android.dialer" to "Aplikasi Telepon Google — pastikan ada dialer lain.",
        "com.google.android.apps.messaging" to "Google Messages (SMS/RCS) — pastikan ada aplikasi SMS lain.",
        "com.android.camera2" to "Kamera bawaan sistem.",
        "com.miui.camera" to "Kamera bawaan MIUI.",
        "com.sec.android.app.camera" to "Kamera bawaan Samsung.",
        "com.google.android.googlequicksearchbox" to "Aplikasi Google / Pencarian & Assistant.",
        "com.google.android.keep" to "Google Keep — catatan cloud."
    )

    private val cautionKeywords = listOf(
        "gallery", "calculator", "weather", "calendar", "launcher",
        "clock", "notes", "browser", "music", "video", "camera",
        "messaging", "dialer", "recorder", "compass", "fmradio"
    )

    fun classify(packageName: String, isSystemApp: Boolean): SafetyClassification {
        val pkg = packageName.lowercase()

        vitalPackages[pkg]?.let { return SafetyClassification(SafetyLevel.VITAL, it) }
        if (vitalPrefixes.any { pkg.startsWith(it) }) {
            return SafetyClassification(
                SafetyLevel.VITAL,
                "Komponen inti layanan Android. Penghapusan dapat mengganggu stabilitas sistem."
            )
        }

        safeBloatwarePackages[pkg]?.let { return SafetyClassification(SafetyLevel.SAFE, it) }
        if (isSystemApp && safeKeywords.any { pkg.contains(it) }) {
            return SafetyClassification(
                SafetyLevel.SAFE,
                "Terdeteksi sebagai layanan analitik, iklan, atau promo bawaan pabrikan."
            )
        }

        cautionPackages[pkg]?.let { return SafetyClassification(SafetyLevel.CAUTION, it) }
        if (isSystemApp && cautionKeywords.any { pkg.contains(it) }) {
            return SafetyClassification(
                SafetyLevel.CAUTION,
                "Aplikasi sistem opsional. Pastikan Anda punya aplikasi pengganti sebelum menghapus."
            )
        }

        return if (isSystemApp) {
            SafetyClassification(
                SafetyLevel.CAUTION,
                "Aplikasi sistem tanpa profil khusus. Disarankan Bekukan (Disable) terlebih dahulu."
            )
        } else {
            SafetyClassification(
                SafetyLevel.SAFE,
                "Aplikasi pengguna pihak ketiga. Aman dikelola atau dicopot pemasangannya."
            )
        }
    }
}
