-- NutriLens - skema database MySQL/MariaDB (backend PHP).
--
-- Disusun ulang dari query di api/*.php & lib/*.php, karena di server
-- produksi tabel dibuat & diubah manual (ALTER TABLE) tanpa file migrasi
-- terpusat. Semua kolom waktu disimpan sebagai UTC (lihat lib/timeutils.php).
--
-- Pakai:  mysql -u root -p nutrilens < schema.sql

SET NAMES utf8mb4;

CREATE TABLE IF NOT EXISTS users (
    id INT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(120) NOT NULL,
    email VARCHAR(120) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    photo_base64 MEDIUMTEXT NULL,                 -- thumbnail foto profil
    created_at DATETIME NOT NULL DEFAULT (UTC_TIMESTAMP())
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS health_profile (
    id INT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NOT NULL UNIQUE,
    height_cm FLOAT NULL,
    weight_kg FLOAT NULL,
    birth_date DATE NULL,
    gender CHAR(1) NULL,                          -- 'L' | 'P'
    has_diabetes TINYINT(1) NOT NULL DEFAULT 0,
    has_hipertensi TINYINT(1) NOT NULL DEFAULT 0,
    has_kolesterol_tinggi TINYINT(1) NOT NULL DEFAULT 0,
    has_penyakit_jantung TINYINT(1) NOT NULL DEFAULT 0,
    updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_health_profile_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

CREATE TABLE IF NOT EXISTS food_diary (
    id INT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NOT NULL,
    food_name VARCHAR(120) NOT NULL,
    type ENUM('packaged', 'non_packaged') NOT NULL,
    gula_g FLOAT NOT NULL DEFAULT 0,
    garam_g FLOAT NOT NULL DEFAULT 0,
    lemak_g FLOAT NOT NULL DEFAULT 0,
    nutri_level CHAR(1) NULL,                     -- 'A'..'D'
    image_base64 MEDIUMTEXT NULL,                 -- thumbnail hasil scan
    items_json MEDIUMTEXT NULL,                   -- rincian per item (non-kemasan)
    scanned_at DATETIME NOT NULL,
    model_source VARCHAR(16) NULL,                -- 'on_device' | 'gemini'
    worst_nutrient VARCHAR(64) NULL,              -- zat penentu Nutri-Level
    highest_nutrient VARCHAR(64) NULL,
    INDEX idx_food_diary_user_scanned (user_id, scanned_at),
    CONSTRAINT fk_food_diary_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Satu baris per pengukuran; hanya metrik yang diukur saat itu yang terisi
-- (lihat _latest_per_metric() di lib/daily_limit.php).
CREATE TABLE IF NOT EXISTS sensor_readings (
    id INT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NOT NULL,
    gula_darah_mgdl FLOAT NULL,
    tekanan_sistolik INT NULL,
    tekanan_diastolik INT NULL,
    kolesterol_total_mgdl FLOAT NULL,
    measured_at DATETIME NOT NULL,
    INDEX idx_sensor_user_measured (user_id, measured_at),
    CONSTRAINT fk_sensor_readings_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;

-- Fitur Chatbot Interaktif.
CREATE TABLE IF NOT EXISTS chat_messages (
    id INT AUTO_INCREMENT PRIMARY KEY,
    user_id INT NOT NULL,
    role ENUM('user', 'assistant') NOT NULL,
    message_text TEXT NULL,
    image_base64 LONGTEXT NULL,
    suggested_scan_mode VARCHAR(20) NULL,         -- 'packaged' | 'non_packaged' | NULL
    created_at DATETIME NOT NULL,
    INDEX idx_chat_user_created (user_id, created_at),
    CONSTRAINT fk_chat_messages_user FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4;
