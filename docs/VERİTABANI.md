# MotusLab — Veritabanı Mimarisi ve Veri Sözlüğü

MotusLab, PostgreSQL'e JDBC üzerinden bağlanır. SQL kurulumu için [README'deki adımları](../README.md#kurulum-çalıştırma-ve-testler), servis ve arayüz akışları için [Mimari Kararlar](KARARLAR.md) belgesini izleyin.

Şema 12 tablo, bir görünüm, dört özel indeks, üç tetikleyici ve çalıştırma kaydı oluşturan `sp_create_run_record` fonksiyonunu içerir. `motuslab_schema.sql` yeni bir veritabanına uygulanır. `motuslab_seed.sql` rol, simülasyon türü ve parametre tanımlarını `ON CONFLICT` ile ekler veya günceller.

---

## 1. Tablolar ve İlişkiler

### Grup 1: Kimlik ve Yetkilendirme

| Tablo | Görevi | Temel Sütunlar ve Kısıtlar |
| :--- | :--- | :--- |
| **`roles`** | Sistem rollerini (`ADMIN`, `RESEARCHER`) tutar. | `id` (PK), `name` (UNIQUE, boş olamaz), `description` (opsiyonel) |
| **`users`** | Kullanıcı hesaplarını tutar. | `id` (PK), `role_id` (FK → `roles`, `RESTRICT`), `username` (UNIQUE), `email` (UNIQUE), `password_hash`, `full_name` (opsiyonel), `is_active` (varsayılan `TRUE`), `last_login_at`, `created_at`, `updated_at` |

### Grup 2: Simülasyon Tanımları ve Deney Yönetimi

| Tablo | Görevi | Temel Sütunlar ve Kısıtlar |
| :--- | :--- | :--- |
| **`simulation_types`** | Desteklenen fizik modellerinin kataloğudur (`UNIFORM_MOTION`, `CONSTANT_ACCEL`, `PROJECTILE_2D`). | `id` (PK), `code` (UNIQUE), `name`, `description` |
| **`parameter_definitions`** | Her simülasyon türünün beklediği parametreleri ve sınırlarını tanımlar. | `id` (PK), `simulation_type_id` (FK → `simulation_types`, `RESTRICT`), `code`, `name`, `unit`, `default_value`, `min_value`, `max_value`, `display_order`<br>• `UNIQUE(simulation_type_id, code)`<br>• `UNIQUE(id, simulation_type_id)`<br>• `CHECK(min_value <= default_value AND default_value <= max_value)` |
| **`experiments`** | Kullanıcıların oluşturduğu deney ana kayıtlarıdır. Arşivlenebilir veya transaction ile kalıcı olarak silinebilir. | `id` (PK), `owner_id` (FK → `users`, `RESTRICT`), `simulation_type_id` (FK → `simulation_types`, `RESTRICT`), `title` (boş olamaz), `description`, `is_archived` (varsayılan `FALSE`), `created_at`, `updated_at`<br>• `UNIQUE(id, simulation_type_id)` |
| **`experiment_members`** | Deney sahibinin dışındaki kullanıcıların paylaşım yetkilerini tutar. Fiziksel silinebilir. | `id` (PK), `experiment_id` (FK → `experiments`, `RESTRICT`), `user_id` (FK → `users`, `RESTRICT`), `permission` (`VIEW`, `RUN`, `EDIT`), `added_at`<br>• `UNIQUE(experiment_id, user_id)` |
| **`experiment_parameters`** | Bir deneyin o anki düzenlenebilir parametre değerleridir. | `id` (PK), `experiment_id`, `simulation_type_id`, `parameter_definition_id`, `value`<br>• **Bileşik FK:** `(experiment_id, simulation_type_id)` → `experiments` ve `(parameter_definition_id, simulation_type_id)` → `parameter_definitions`<br>• `UNIQUE(experiment_id, parameter_definition_id)` |

### Grup 3: Çalıştırma, Sonuç ve Denetim

| Tablo | Görevi | Temel Sütunlar ve Kısıtlar |
| :--- | :--- | :--- |
| **`simulation_runs`** | Bir deneyin her bir çalıştırmasının ana kaydıdır. | `id` (PK), `experiment_id` (FK → `experiments`, `RESTRICT`), `run_number` (`> 0`), `name` (opsiyonel), `notes` (opsiyonel), `triggered_by` (FK → `users`, `RESTRICT`), `status` (`CREATED`, `RUNNING`, `COMPLETED`, `FAILED`), `created_at`, `started_at`, `finished_at`, `error_message`<br>• `UNIQUE(experiment_id, run_number)`<br>• Her iki zaman damgası doluysa `finished_at >= started_at` |
| **`run_parameter_snapshots`** | Çalıştırma kaydı açılırken alınan parametre değeri kopyalarını tutar. Uygulama bu değerleri sonradan düzenlemez. | `id` (PK), `run_id` (FK → `simulation_runs`, `CASCADE`), `parameter_definition_id` (FK → `parameter_definitions`, `RESTRICT`), `value`<br>• `UNIQUE(run_id, parameter_definition_id)` |
| **`run_samples`** | Grafik çizimi ve CSV dışa aktarımı için zaman serisi noktalarını tutar. | `id` (PK), `run_id` (FK → `simulation_runs`, `CASCADE`), `sample_index` (`>= 0`), `time_seconds` (`>= 0`), `position_x`, `position_y` (1B modellerde NULL), `velocity_x`, `velocity_y` (1B modellerde NULL)<br>• `UNIQUE(run_id, sample_index)` |
| **`run_metrics`** | Çalıştırma sonunda hesaplanan özet metrikleri standart kodlarla tutar. | `id` (PK), `run_id` (FK → `simulation_runs`, `CASCADE`), `metric_code`, `metric_value`, `unit`<br>• `UNIQUE(run_id, metric_code)` |
| **`run_status_history`** | Çalıştırma durum geçişlerinin denetim (log) tablosudur. Yalnızca trigger tarafından doldurulur. | `id` (PK), `run_id` (FK → `simulation_runs`, `CASCADE`), `old_status` (ilk kayıtta NULL), `new_status`, `changed_at` |

---

## 2. Silme ve Bütünlük Politikaları

- **`ON DELETE RESTRICT`:** `roles`, `users`, `simulation_types`, `parameter_definitions` ve `experiments` tabloları bağlı kayıtları varken doğrudan silinemez.
    - **Kullanıcılar:** Yönetici panelinden `is_active = FALSE` ile pasife alınır.
    - **Deneyler:** `is_archived = TRUE` iken deney bilgisi ve parametreleri düzenlenemez, yeni çalıştırma başlatılamaz. Deney sahibi veya `ADMIN` kalıcı silme istediğinde `ExperimentDao.delete()` tek bir transaction içinde sırasıyla `simulation_runs`, `experiment_members`, `experiment_parameters` ve `experiments` kayıtlarını siler.
- **`ON DELETE CASCADE`:** `simulation_runs` tablosundan bir çalıştırma silindiğinde ona bağlı `run_parameter_snapshots`, `run_samples`, `run_metrics` ve `run_status_history` kayıtları veritabanı tarafından otomatik silinir.
- **Parametre Türü Koruması:** `experiment_parameters` tablosundaki bileşik yabancı anahtarlar sayesinde bir deneye yalnızca kendi simülasyon türüne ait parametreler eklenebilir.

---

## 3. Veritabanı Programlama Nesneleri ve Görünümler

### View: `vw_experiment_summary`

- **Amaç:** `experiments`, `users` ve `simulation_types` tablolarını birleştirerek her deney için `LATERAL` alt sorgu ile `run_count` ve `last_run_number` özetlerini tek görünümde sunar.
- **Kullanım:** `ExperimentDao` içindeki `findAccessibleByUser` ve `findById` bu görünümü kullanır. Listeleme sorgusu sahip olunan ve paylaşılmış deneyleri filtreler, ayrıca `COMPLETED` çalıştırma sayısını hesaplar. `completed_run_count` listeleme sorgusuna aittir.

### Trigger 1: `trg_simulation_run_status` (`fn_track_simulation_run_status`)

- **Çalışma Zamanı:** `simulation_runs` tablosunda `AFTER INSERT OR UPDATE OF status`.
- **İşlevi:**
    1. Yeni çalıştırma eklendiğinde (`INSERT`) `run_status_history` tablosuna `NULL -> CREATED` kaydı atar.
    2. Geçersiz durum geçişlerini engeller ve işlemi geri alır (rollback):
    - `COMPLETED` veya `FAILED` durumundan başka bir duruma geçilemez. Yetkili kullanıcı çalıştırmanın adını ve notunu düzenleyebilir veya kaydı silebilir.
    - `CREATED` yalnızca `RUNNING` veya `FAILED` olabilir.
    - `RUNNING` yalnızca `COMPLETED` veya `FAILED` olabilir.
    3. Geçerli her geçişi tarih/saat bilgisiyle `run_status_history` tablosuna yazar.

### Trigger 2 & 3: `trg_users_updated_at` ve `trg_experiments_updated_at` (`fn_set_updated_at`)

- **Çalışma Zamanı:** `users` ve `experiments` tablolarında `BEFORE UPDATE`.
- **İşlevi:** Kayıt güncellendiğinde `NEW.updated_at := CURRENT_TIMESTAMP` atamasını otomatik yaparak zaman damgası tutarlılığını veritabanı seviyesinde garanti eder.

### Stored Function: `sp_create_run_record(p_experiment_id, p_user_id)`

- **Dönüş Tipi:** `INTEGER` (oluşturulan `run_id`).
- **Java Çağrımı:** `SELECT sp_create_run_record(?, ?)`
- **İşlevi (tek transaction içinde):**
    1. Kullanıcının var olduğunu ve `is_active = TRUE` olduğunu doğrular.
    2. İlgili `experiments` satırını `FOR UPDATE` ile kilitler; deneyin var olduğunu ve `is_archived = FALSE` olduğunu doğrular.
    3. Kullanıcının yetkisini kontrol eder (deney sahibi veya `experiment_members` tablosunda `RUN`/`EDIT` yetkisi).
    4. Deney bazında sıradaki çalıştırma numarasını mevcut satırlardan (`COALESCE(MAX(run_number), 0) + 1`) hesaplar. En yüksek numaralı kayıt silinirse bu numara sonraki çalıştırmada yeniden kullanılabilir.
    5. `simulation_runs` tablosuna `CREATED` durumunda yeni kayıt ekler.
    6. `experiment_parameters` tablosundaki güncel değerleri `run_parameter_snapshots` tablosuna kopyalar.
    7. Oluşan `run_id` değerini döndürür.

---

## 4. Java çalıştırma akışı

1. `SimulationRunDao.tryRunExclusively`, ilgili deney için PostgreSQL oturum düzeyinde `pg_try_advisory_lock` alır ve kilit bağlantısını çalıştırma boyunca açık tutar. `sp_create_run_record` içindeki satır kilidi kayıt ve numara tahsisini korur.
2. `SimulationRunService` kaydı `RUNNING` durumuna geçirir. Motorun girdi haritasını `run_parameter_snapshots` verisinden, parametre kodu ve değeriyle oluşturur. Daha sonra düzenlenen deney parametreleri bu çalıştırmanın girdilerini değiştirmez.
3. `SimulationRunDao.saveResultsAndComplete` zaman serisini, metrikleri ve `COMPLETED` durumunu aynı transaction içinde yazar. Bir çalışma hatasında servis `FAILED` durumunu ve hata mesajını kaydetmeyi dener. JDBC hata durumunda işlem sınırındaki yazımlar geri alınır.
4. Çalışma alanı, seçili çalıştırmanın verilerini sonuç ekranları ve alt panel için servis üzerinden okur. Alt panel zaman serisini, snapshot'ı ve tetikleyicinin tuttuğu durum geçmişini ayrı tablolarda gösterir. CSV tamamlanmış çalıştırmanın tüm örneklerini içerir.

## 5. Performans İndeksleri

| İndeks Adı | Tablo ve Sütunlar | Amaç |
| :--- | :--- | :--- |
| `idx_experiments_owner_archived` | `experiments(owner_id, is_archived)` | Kullanıcının aktif/arşivli deneylerini hızlı listeleme |
| `idx_experiment_members_user` | `experiment_members(user_id)` | Kullanıcıyla paylaşılan deneyleri hızlı getirme |
| `idx_simulation_runs_exp_status` | `simulation_runs(experiment_id, status)` | Deney geçmişi ve `COMPLETED` karşılaştırma sorguları |
| `idx_run_status_history_run_time` | `run_status_history(run_id, changed_at)` | Durum geçmişini kronolojik çekme |
| `uq_sim_runs_exp_number` *(otomatik)* | `simulation_runs(experiment_id, run_number)` | Deney içi çalıştırma numarası tekilliği ve sıralama |
| `uq_run_samples_run_index` *(otomatik)* | `run_samples(run_id, sample_index)` | Grafik zaman serilerini sıralı ve hızlı okuma |
