<p align="center">
  <img src="src/main/resources/images/logo-full.png" alt="MotusLab logosu" width="240" />
</p>

# MotusLab — Deney ve Simülasyon Verisi Yönetim Sistemi

![Status](https://img.shields.io/badge/Status-In%20Progress-yellow.svg) ![Java](https://img.shields.io/badge/Java-25-blue.svg) ![JavaFX](https://img.shields.io/badge/GUI-JavaFX%2025-orange.svg) ![PostgreSQL](https://img.shields.io/badge/Database-PostgreSQL-336791.svg) ![Maven](https://img.shields.io/badge/Build-Maven-C71A36.svg)

**MotusLab**, fizik deneyleri oluşturmak, simülasyon çalıştırmak ve sonuçları incelemek için kullanılan bir masaüstü uygulamasıdır. JavaFX arayüzü PostgreSQL'e servisler ve JDBC üzerinden bağlanır. Çalıştırmaların parametre snapshot'ı ve durum geçmişi saklanır. Tamamlanan çalıştırmaların zaman serisi ve özet metrikleri de kaydedilir.

## Çalışma alanı

- **Islands düzeni.** Explorer'dan açılan her deney kendi sekmesine yerleşir. Zaten açık bir deney yeniden seçildiğinde mevcut sekmesine geçilir. Deney sekmesi yokken Genel Bakış ekranı ilk deney oluşturma veya son açılan deneye dönme eylemini sunar. **İnceleme Modu** Explorer, Parametreler ve alt veri panelini geçici olarak gizler. Çıkışta önceki panel görünürlüğü ve bölücü konumları geri yüklenir.
- **Deney ve parametreler.** Parametre editörü sayı ve aralık hatalarını ilgili alanın altında gösterir. Değişen alanlar işaretlenir. Tek bir parametre varsayılana, formun tamamı son kaydedilen değerlere döndürülebilir. Sekme değişiminde seçili çalıştırma, görünüm modu ve taslak sekmeye ait kalır. Kapatılıp aynı oturumda yeniden açılan deneyin kaydedilmemiş taslağı geri yüklenir.
- **Sonuçları inceleme.** **Grafikler** özet metrikleri, yakınlaştırmayı ve koordinat okumayı sunar. **Canlı Sahne** hareketi oynatır, tek örnek ileri/geri adımlamayı ve 2B modellerde eşit eksen ölçeğini destekler. **Karşılaştır** aynı deneydeki iki tamamlanmış çalıştırmanın eğrilerini, metrik farklarını ve değişen parametrelerini gösterir.
- **Ham veri ve dışa aktarma.** Alt panelde **Ham Veri**, **Parametre Snapshot** ve **Durum Geçmişi** sekmeleri bulunur. Seçili satırlar sekmeyle ayrılmış metin olarak kopyalanabilir. Tamamlanmış çalıştırmalarda **CSV** düğmesi, özet metrikleri ve tüm zaman serisi örneklerini UTF-8 dosyasına yazar.
- **Hesap ve tercihler.** Hesap menüsünde **Profilim**, yetkili kullanıcılar için **Yönetim** ve **Oturumu Kapat** bulunur. Deneyler `VIEW`, `RUN` veya `EDIT` yetkisiyle paylaşılabilir. Ayarlarda Açık/Koyu tema, TR/EN, açılışta son deneye dönme, panel yerleşimini sıfırlama, varsayılan oynatma hızı, 2B eşit eksen ölçeği ve son CSV klasörü tercihi bulunur. Tema ve dil açık deney sekmeleri korunarak uygulanır.

### Klavye kısayolları

| Kısayol | İşlem |
|---|---|
| `Ctrl+P` | Komut paletini açar. Deney arar ve açar, yetki uygunsa aktif deneyi çalıştırır, görünüm veya İnceleme Modunu değiştirir. Palet içinde ok tuşlarıyla gezinilir, `Enter` uygular. |
| `F5` / `Ctrl+R` | Aktif deneyi çalıştırır. |
| `Ctrl+S` | Kaydetme yetkisi varsa aktif deneyin parametrelerini kaydeder. |
| `Ctrl+B` / `Ctrl+I` / `Ctrl+J` | Sırasıyla Explorer, Parametreler ve alt veri panelini açar veya kapatır. |
| `Ctrl+Tab` / `Ctrl+Shift+Tab` | Sonraki veya önceki deney sekmesine geçer. |
| `Ctrl+W` | Aktif deney sekmesini kapatır. |
| `Esc` | Önce komut paletini kapatır. Palet kapalıyken İnceleme Modundan çıkar. |

## Desteklenen simülasyon modelleri

| Model | Kod | Temel parametreler | Üretilen metrikler |
|---|---|---|---|
| Düzgün Doğrusal Hareket | `UNIFORM_MOTION` | `initial_position`, `velocity`, `duration`, `time_step` | `total_time`, `final_position`, `displacement`, `max_speed` |
| Sabit İvmeli Hareket | `CONSTANT_ACCEL` | `initial_position`, `initial_velocity`, `acceleration`, `duration`, `time_step` | `total_time`, `final_position`, `displacement`, `final_velocity`, `max_speed` |
| 2B Eğik Atış | `PROJECTILE_2D` | `initial_height`, `initial_speed`, `launch_angle`, `gravity`, `time_step` | `flight_time`, `range`, `max_height`, `impact_speed`, `max_speed` |

Modelleri `SimulationEngine` seçer. Hesap sırasında servis, çalıştırma için PostgreSQL'e kaydedilmiş snapshot'ı okur. Grafiklerde seri başına en fazla 500 örnek çizilir. Veritabanı, Ham Veri ve CSV tüm örnekleri kullanır.

## Mimari ve proje yapısı

Tek Maven modülünde programatik JavaFX 25, AtlantaFX, Ikonli, PostgreSQL JDBC, jBCrypt ve JUnit 5 kullanılır.

```text
src/
├── main/
│   ├── java/com/motuslab/
│   │   ├── MainApp.java
│   │   ├── config/           PostgreSQL bağlantı yapılandırması
│   │   ├── dao/              JDBC sorguları ve işlem sınırları
│   │   ├── exception/        Uygulama istisnaları
│   │   ├── model/            Uygulama ve kalıcı veri modelleri
│   │   ├── service/          İş kuralları, yetki, oturum, tercihler ve CSV
│   │   ├── simulation/       Motor, sonuç, örnek ve model/ altındaki fizik modelleri
│   │   └── ui/
│   │       ├── workbench/    DashboardView, OverviewView, ExplorerPane, BottomDrawer ve palet
│   │       ├── experiment/   ExperimentWorkspace, ExperimentDetailPane, ExperimentParameterEditor,
│   │       │                 sonuç görünümleri ve deney/çalıştırma diyalogları
│   │       ├── account/      AuthView, ProfileDialog, AdminDialog ve AdminView
│   │       ├── WindowTitleBar.java
│   │       ├── SettingsDialog.java
│   │       ├── I18n.java
│   │       ├── UiTheme.java
│   │       ├── UiTasks.java
│   │       └── UiHelper.java
│   └── resources/
│       ├── css/              motuslab.css
│       ├── db/               motuslab_schema.sql ve motuslab_seed.sql
│       ├── fonts/            Inter ve JetBrains Mono
│       ├── images/           Uygulama logoları
│       ├── messages_tr.properties
│       ├── messages_en.properties
│       └── config.properties.example
└── test/java/com/motuslab/
    ├── simulation/          SimulationEngineTest
    └── service/             SimulationRunServiceTest
```

`DashboardView` Islands kabuğunu, sekmeleri ve kısayolları yönetir. `ExperimentWorkspace` seçili çalıştırmayı, arka plan yüklemelerini, taslağı ve kaydet/çalıştır akışını yönetir. `ExperimentParameterEditor` parametre alanları, slider senkronizasyonu ve doğrulamadan sorumludur.

PostgreSQL şeması 12 tablo, bir özet görünümü, dört özel indeks, üç tetikleyici ve çalıştırma kaydı oluşturan bir fonksiyon içerir. Tablolar ve çalıştırma işlemleri [Veritabanı Rehberi](docs/VERİTABANI.md), paket sınırları ve erişim kuralları [Mimari Kararlar](docs/KARARLAR.md) belgesinde açıklanır.

## Kurulum, çalıştırma ve testler

### 1. Gereksinimler

- JDK 25 ve Maven 3.9+
- PostgreSQL ve kurulum için `psql` istemcisi. Kurulum örneğinde PostgreSQL 15+ kullanılır.

### 2. Veritabanını hazırla

PostgreSQL'de `motuslab` veritabanını oluştur ve proje kökünde önce şemayı, sonra başlangıç verilerini yükle. Komutlardaki `postgres` yerine gerekirse kendi bağlantı kullanıcını yaz.

```bash
psql -U postgres -d motuslab -f src/main/resources/db/motuslab_schema.sql
psql -U postgres -d motuslab -f src/main/resources/db/motuslab_seed.sql
```

Şema boş bir veritabanına uygulanır. Seed, roller ile simülasyon ve parametre tanımlarını ekler veya günceller. Kayıt sırasında sistemde yönetici yoksa yeni hesaba `ADMIN`, yönetici varsa `RESEARCHER` rolü verilir.

### 3. Bağlantıyı yapılandır

[src/main/resources/config.properties.example](src/main/resources/config.properties.example) dosyasını proje köküne `config.properties` adıyla kopyala ve kendi JDBC bağlantı bilgilerini gir.

```properties
db.url=jdbc:postgresql://localhost:5432/motuslab
db.user=postgres
db.password=sifreniz
```

`DatabaseConnection` ilk bağlantıda önce çalışma dizinindeki dosyayı, o dosya yoksa sınıf yolundaki `config.properties` dosyasını okur. PostgreSQL kimlik doğrulaman izin veriyorsa `db.password=` boş kalabilir. Kök `config.properties` Git tarafından yok sayılır. Maven, `config.properties` dosyalarını derleme çıktısına ve JAR'a almaz.

### 4. Test et ve çalıştır

```bash
mvn test-compile
mvn test
mvn javafx:run
```

`mvn test-compile` uygulamayı ve test kaynaklarını derler. `mvn test` JUnit 5 testlerini Surefire ile çalıştırır. `mvn javafx:run` giriş noktası `com.motuslab.MainApp` olan masaüstü uygulamasını açar.

`SimulationEngineTest` üç hareket modelinin hesaplarını ve geçersiz girdileri kapsar. `SimulationRunServiceTest`, deney zaten çalışıyorsa ikinci kaydın oluşturulmamasını ve hesapta güncel deney değerleri yerine kayıtlı çalıştırma snapshot'ının kullanılmasını doğrular. Bu testler canlı PostgreSQL bağlantısı gerektirmez.
