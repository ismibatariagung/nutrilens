<?php
/**
 * response.php - MULAI output buffering sesegera mungkin (baris pertama
 * file ini, yang di-require paling awal di setiap endpoint). Ini pertahanan
 * terhadap output "nyasar" yang bisa merusak JSON - misalnya karakter BOM
 * tersembunyi di awal file (sering muncul kalau file di-edit pakai text
 * editor tertentu di Windows lalu di-save ulang), atau PHP Warning/Notice
 * yang otomatis ter-print ke output kalau display_errors aktif di hosting.
 * Tanpa ini, output nyasar itu akan nempel SEBELUM JSON dikirim, dan Gson
 * di Android akan gagal parse dengan error "malformed JSON at line 1
 * column 1" - persis kejadian yang sempat terjadi di daily_limit.php.
 */
ob_start();

/**
 * Jaring pengaman TAMBAHAN untuk kasus yang lebih parah dari sekadar output
 * nyasar: FATAL ERROR yang menghentikan script SEBELUM sempat mencapai
 * json_response() sama sekali (mis. memory habis saat encode gambar besar,
 * waktu eksekusi PHP habis menunggu API eksternal, error yang tidak
 * ketangkep). Kalau itu terjadi, PHP sendiri yang akan mencetak pesan error
 * (teks/HTML, BUKAN JSON) ke output - persis penyebab "malformed JSON" yang
 * dilihat di Android. register_shutdown_function() ini SELALU dipanggil PHP
 * di akhir eksekusi apapun penyebabnya, jadi bisa dipakai untuk mendeteksi
 * kondisi itu dan menggantinya dengan JSON yang valid.
 */
register_shutdown_function(function () {
    $error = error_get_last();
    $is_fatal = $error !== null && in_array($error['type'], [E_ERROR, E_PARSE, E_CORE_ERROR, E_COMPILE_ERROR], true);
    if (!$is_fatal) {
        return; // script selesai normal (baik lewat json_response() atau tanpa error) - tidak perlu apa-apa
    }
    while (ob_get_level() > 0) {
        ob_end_clean();
    }
    if (!headers_sent()) {
        http_response_code(500);
        header('Content-Type: application/json; charset=utf-8');
    }
    echo json_encode([
        'error' => 'Server error: ' . $error['message'] . ' (di ' . basename($error['file']) . ' baris ' . $error['line'] . ')',
    ], JSON_UNESCAPED_UNICODE);
});

/**
 * to_iso() - ubah datetime MySQL "Y-m-d H:i:s" (spasi) jadi format ISO-T
 * "Y-m-dTH:i:s" (huruf T) - SELURUH app Android mengasumsikan format ini
 * (warisan backend Python lama yang pakai isoformat()). MySQL secara
 * native menghasilkan format berspasi, BUKAN 'T' - kalau tidak dikonversi
 * di sini, parsing tanggal di Android (FoodDiaryCardBuilder, dll) gagal
 * senyap, menampilkan waktu kosong atau salah kelompok tanggal.
 *
 * WAJIB dipakai di SETIAP tempat yang mengirim kolom datetime (scanned_at,
 * measured_at, created_at, updated_at) ke response JSON.
 */
function to_iso(?string $mysql_datetime): ?string {
    if ($mysql_datetime === null) {
        return null;
    }
    return str_replace(' ', 'T', $mysql_datetime);
}

/**
 * json_response() - kirim response JSON lalu hentikan eksekusi.
 * Setara dengan `return jsonify(...), status` di Flask.
 */
function json_response($data, int $status = 200): void {
    // Buang SEMUA output yang sempat nyasar sebelum titik ini (BOM, warning,
    // notice, atau echo debug yang lupa dihapus) - supaya body response
    // dijamin HANYA berisi JSON murni, apapun yang terjadi sebelumnya.
    while (ob_get_level() > 0) {
        ob_end_clean();
    }
    http_response_code($status);
    header('Content-Type: application/json; charset=utf-8');
    // JSON_UNESCAPED_UNICODE supaya teks Indonesia (mis. pesan error) tidak
    // berubah jadi \uXXXX di response.
    echo json_encode($data, JSON_UNESCAPED_UNICODE);
    exit;
}

/**
 * get_json_body() - parse JSON body dari request, setara dengan
 * `request.get_json(silent=True) or {}` di Flask. Selalu return array
 * (kosong kalau body bukan JSON valid), supaya endpoint tidak perlu cek null.
 */
function get_json_body(): array {
    $raw = file_get_contents('php://input');
    $data = json_decode($raw, true);
    return is_array($data) ? $data : [];
}

/**
 * cors_headers() - opsional, aktifkan kalau nanti perlu test dari browser/
 * Postman dengan origin berbeda. Android native tidak kena CORS, jadi ini
 * tidak wajib untuk app-nya sendiri.
 */
function cors_headers(): void {
    header('Access-Control-Allow-Origin: *');
    header('Access-Control-Allow-Methods: GET, POST, PUT, DELETE, OPTIONS');
    header('Access-Control-Allow-Headers: Content-Type, Authorization');
    if ($_SERVER['REQUEST_METHOD'] === 'OPTIONS') {
        http_response_code(204);
        exit;
    }
}
