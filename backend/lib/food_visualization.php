<?php
/**
 * food_visualization.php - gambar poligon deteksi + label nama makanan di
 * atas foto asli, pakai GD (library gambar bawaan PHP, umumnya sudah aktif
 * di hosting - beda dari OpenCV yang tidak tersedia).
 *
 * Dipakai untuk isi field visualization_base64 di response nonpackaged-scan.php
 * - inilah gambar yang disimpan ke Food Diary (bukan foto polos), supaya
 * user bisa lihat apa yang terdeteksi sistem.
 */

/** _fv_format_label() - "ayam_goreng" -> "Ayam Goreng" */
function _fv_format_label(string $class_name): string {
    return ucwords(str_replace('_', ' ', $class_name));
}

const FV_PALETTE = [
    [255, 59, 48],   // merah
    [52, 199, 89],   // hijau
    [0, 122, 255],   // biru
    [255, 149, 0],   // oranye
    [175, 82, 222],  // ungu
    [255, 45, 85],   // pink
    [50, 173, 230],  // cyan
];

// Alpha isi mask, disamakan "rasa"-nya dengan versi on-device
// (FoodVisualization.kt: Paint.alpha = 120 dari skala 0-255). Skala alpha
// GD kebalik & lebih sempit (0 = solid opaque, 127 = tembus pandang total).
// `const` HARUS di top-level file (bukan di dalam function) - itu batasan
// bahasa PHP, bukan gaya penulisan.
const FV_FILL_ALPHA_GD = 100; // ~47% opacity, senada dgn alpha=120/255 di Android

/**
 * draw_food_visualization() - gambar poligon + label di atas foto.
 *
 * @param string $image_data byte mentah foto asli (belum di-base64)
 * @param array $items setiap elemen: ['class_name'=>string, 'polygon_px'=>array flat [x1,y1,x2,y2,...]]
 * @return string|null base64 JPEG hasil gambar, atau null kalau GD tidak tersedia/gagal
 */
function draw_food_visualization(string $image_data, array $items): ?string {
    if (!function_exists('imagecreatefromstring')) {
        return null; // ekstensi GD tidak aktif di hosting - gagal senyap, endpoint tetap jalan tanpa visualisasi
    }

    $img = @imagecreatefromstring($image_data);
    if ($img === false) {
        return null;
    }

    // Wajib true color + alpha blending ON supaya imagefilledpolygon() pakai
    // warna alpha (imagecolorallocatealpha) beneran nge-blend transparan ke
    // foto asli, bukan cuma nimpa solid. imagecreatefromstring() bisa saja
    // mengembalikan gambar palette (mis. dari PNG lama), makanya
    // di-convert paksa ke true color dulu.
    if (!imageistruecolor($img)) {
        imagepalettetotruecolor($img);
    }
    imagealphablending($img, true);

    // Ketebalan garis & ukuran font disesuaikan proporsional terhadap
    // resolusi foto, supaya tetap terlihat jelas baik di foto kecil maupun besar.
    $img_w = imagesx($img);
    $thickness = max(3, (int) round($img_w / 400));
    imagesetthickness($img, $thickness);

    $white = imagecolorallocate($img, 255, 255, 255);
    $font = 5; // font besar bawaan GD (tidak butuh file .ttf eksternal)

    foreach ($items as $i => $item) {
        $points = $item['polygon_px'] ?? [];
        if (count($points) < 6) { // minimal 3 titik (x,y) x 3 = 6 nilai
            continue;
        }
        $num_points = (int) (count($points) / 2);

        $color_rgb = FV_PALETTE[$i % count(FV_PALETTE)];
        $color = imagecolorallocate($img, $color_rgb[0], $color_rgb[1], $color_rgb[2]);
        $fill_color = imagecolorallocatealpha($img, $color_rgb[0], $color_rgb[1], $color_rgb[2], FV_FILL_ALPHA_GD);

        // Isi dulu (semi-transparan) baru garis tepi solid di atasnya -
        // urutan sama seperti draw() di FoodVisualization.kt (mask dulu,
        // outline belakangan) supaya tepinya tetap kelihatan tegas.
        imagefilledpolygon($img, $points, $num_points, $fill_color);
        imagepolygon($img, $points, $num_points, $color);

        $label = _fv_format_label($item['class_name'] ?? 'unknown');
        $text_w = imagefontwidth($font) * strlen($label);
        $text_h = imagefontheight($font);

        $label_x = (int) $points[0];
        $label_y = (int) $points[1] - $text_h - 10;
        if ($label_y < 0) {
            $label_y = (int) $points[1] + 6;
        }

        // Kotak latar solid di belakang teks supaya tetap terbaca di atas
        // foto makanan yang warnanya bisa macam-macam.
        imagefilledrectangle($img, $label_x - 4, $label_y - 3, $label_x + $text_w + 4, $label_y + $text_h + 5, $color);
        imagestring($img, $font, $label_x, $label_y, $label, $white);
    }

    ob_start();
    imagejpeg($img, null, 88);
    $jpeg_bytes = ob_get_clean();
    imagedestroy($img);

    if ($jpeg_bytes === false || $jpeg_bytes === '') {
        return null;
    }
    return base64_encode($jpeg_bytes);
}
