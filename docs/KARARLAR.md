# MotusLab — Proje ve Mimari Kararlar

MotusLab, deneyleri tanımlayan, fizik simülasyonlarını çalıştıran ve sonuçları PostgreSQL'de saklayan bir JavaFX masaüstü uygulamasıdır. Tek Maven modülü, programatik JavaFX görünümleri ve doğrudan JDBC erişimi kullanır. Kurulum ve kullanım komutları [README](../README.md), SQL nesneleri ve veri sözlüğü [Veritabanı Rehberi](VERİTABANI.md) belgesinde yer alır.

## 1. Paketler ve sorumluluklar

| Paket / sınıf | Sorumluluk |
|---|---|
| `com.motuslab.MainApp` | JavaFX giriş noktası. Ana pencereyi, özel başlık çubuğunu, font ve ikonları kurar. Giriş ve çalışma alanı sahneleri arasında geçiş yapar. |
| `ui.workbench` | `DashboardView` Islands düzenini, deney sekmelerini, kısayolları, panel yerleşimini ve son deney bağlamını yönetir. `OverviewView`, `ExplorerPane`, `ActivityBar`, `RightToolBar`, `BottomDrawer`, `StatusBar` ve `CommandPalette` çalışma alanına aittir. |
| `ui.experiment` | `ExperimentWorkspace` deney sekmesinin seçili çalıştırmasını, arka plan görevlerini ve kaydet/çalıştır yaşam döngüsünü yönetir. `ExperimentDetailPane` üst araç çubuğunu, görünüm modlarını ve Inspector yerleşimini kurar. `ExperimentParameterEditor` alanları, slider senkronizasyonunu, doğrulamayı ve sıfırlamayı yönetir. `RunResultPane`, `PlaybackPane`, `ComparisonView` ve `RunActionsPane` sonuçları ve seçili çalıştırma eylemlerini sunar. `ExperimentActions` ve bu paketteki diyaloglar deney oluşturma, düzenleme, paylaşma, arşivleme ve silme akışlarını yürütür. |
| `ui.account` | `AuthView` giriş ve kaydı, `ProfileDialog` kişisel hesap işlemlerini, `AdminDialog` ve `AdminView` yönetici araçlarını sunar. |
| `ui` | `WindowTitleBar`, `SettingsDialog`, `I18n`, `UiTheme`, `UiTasks` ve `UiHelper` ortak pencere, görünüm, yerelleştirme ve görev altyapısını sağlar. |
| `service` | Deney ve çalıştırma iş kuralları, yetkilendirme, oturum, hesap işlemleri, yerel tercihler ve CSV dışa aktarma. |
| `dao`, `config` | DAO'lar sorguları, sonuç eşlemelerini ve transaction sınırlarını yönetir. `DatabaseConnection`, yapılandırmayı ilk bağlantıda okur ve JDBC bağlantısı açar. |
| `model`, `exception` | Uygulama ve kalıcı veri modelleri ile doğrulama, yetki, bulunamayan kayıt, JDBC ve dışa aktarma hataları. |
| `simulation`, `simulation.model` | `SimulationEngine`, tür koduna göre bir `PhysicsModel` seçer. Motor, JavaFX ve JDBC bağımlılığı olmadan `SimulationResult` ve `SimulationSample` üretir. `RunSample` kalıcı çalıştırmanın örnek kaydıdır. |

Kaynak ağacının özeti [README'deki proje yapısında](../README.md#mimari-ve-proje-yapısı) bulunur. Tema `src/main/resources/css/motuslab.css`, çeviriler `messages_tr.properties` ve `messages_en.properties`, SQL dosyaları `src/main/resources/db/` altındadır.

## 2. Çalışma alanı ve iş akışları

- **Sekmeler ve Genel Bakış.** Her açık deneyin tek sekmesi vardır. Explorer arama, kategori seçimi ve `Enter` ile deney açmayı destekler. Sekme yokken Genel Bakış ilk deney oluşturmayı, son deneyleri ve erişilebilir bir kayıt varsa **Son Açılan** satırını sunar. Son açılan bağlamı kullanıcıya özel deney kimliği, çalıştırma kimliği ve görünüm modundan oluşur. Kayıtlı çalıştırma bulunamazsa mevcut ilk çalıştırma seçilir. Kayıtlı deney erişilebilir listede yoksa son deney kaydı temizlenir.
- **Parametreler ve taslak.** Inspector değişen değerleri işaretler ve sayı ya da aralık hatasını alanın altında gösterir. Hatalı düzenleme kaydetme ve çalıştırmayı engeller. Varsayılana dönme tek parametreyi, Son Kaydedilene Dön formun tamamını etkiler. `ExperimentWorkspace.Session`, aynı çalışma alanında kapanıp yeniden açılan sekmelerin taslaklarını ve süren kaydetme/çalıştırma işlemlerini izler. Taslaklar çalışma alanının belleğinde tutulur.
- **İnceleme.** Grafikler seçili çalıştırmanın metriklerini ve zaman serisi eğrilerini gösterir. Canlı Sahne oynatma, zaman çizelgesi, örnek adımlama, geçen/toplam süre ve 2B eşit eksen ölçeği sunar. Karşılaştırma aynı deneye ait iki tamamlanmış çalıştırmanın eğrilerini, metrik farklarını ve parametre snapshot farklarını gösterir. Yeni A/B çifti yüklenirken önceki çiftin sonucu kaldırılır.
- **Alt veri paneli.** Ham Veri, Parametre Snapshot ve Durum Geçmişi seçili çalıştırmaya bağlıdır. Başlık deney ve çalıştırmayı belirtir, örnekler hazırsa sayısını gösterir. Başarısız çalıştırmanın boş Ham Veri görünümü Durum Geçmişine yönlendirir. Tablo satırları panoya sekmeyle ayrılmış metin olarak kopyalanabilir.
- **Komut paleti ve İnceleme Modu.** Başlık çubuğundaki arama düğmesi ve `Ctrl+P` aynı paleti açar. Palet deney açmayı, yetki ve çalıştırma durumuna göre simülasyon başlatmayı, görünüm ve İnceleme Modu değiştirmeyi destekler. `Esc` paleti kapatıp odağı geri verir. Palet kapalıyken `Esc`, İnceleme Modundan çıkıp panel görünürlüğünü ve bölücü konumlarını geri yükler.
- **Profil ve yönetim.** Hesap menüsündeki Profilim ad ve e-posta düzenleme ile şifre değiştirmeyi sunar. Yönetim ayrı bir diyalogda Kullanıcılar sekmesiyle açılır. Sistem İstatistikleri sekmesi ilk seçildiğinde verisini yükler.
- **Tema, dil ve yerel tercihler.** Ayarlar Açık/Koyu temayı, TR/EN dilini, son deneye dönmeyi, panel yerleşimini sıfırlamayı, oynatma hızı ve 2B ölçek varsayılanlarını, son CSV klasörünü yönetir. Tema ve dil geçişi mevcut sahne ve sekmeler üzerinde uygulanır. `I18n` arayüz metinlerini `ResourceBundle` ile, simülasyon türlerini ve parametreleri sabit kodlarıyla çözer. Deney adı ve açıklaması kullanıcı verisi olarak kalır. `AppPreferences`, tercihleri `java.util.prefs.Preferences` üzerinden `/com/motuslab/service/desktop` düğümünde tutar. Son açılan kayıtları MotusLab kullanıcı kimliğine göre saklanır.

## 3. Arka plan görevleri ve çalıştırma

`UiTasks`, JDBC çağrıları, simülasyon hesabı ve CSV yazımı için JavaFX `Task` kullanır. Görev, başlatan kullanıcıyı `SessionManager.withUser` ile görev kapsamına bağlar. UI geri çağrıları oturum değiştiğinde uygulanmaz. `ExperimentWorkspace` sekmenin hâlâ açık olduğunu, yükleme sürümünü ve seçili çalıştırmayı kontrol eder. Çalıştırmanın örnek, metrik ve denetim verileri ilgili görünüm veya panel ihtiyaç duyduğunda yüklenir. Karşılaştırma sonucu yalnızca deney ve A/B seçimi güncelse gösterilir.

1. **Çalıştır**, `F5`, `Ctrl+R` ve palet ortak sekme eylemine bağlanır. Parametre düzenleme yetkisi varsa arayüz önce alanları doğrulayıp kaydeder. Çalışma alanı oturumu aynı deney için ikinci bir çalıştırma başlatılmasını engeller.
2. `SimulationRunDao.tryRunExclusively`, deney için PostgreSQL oturum düzeyinde `pg_try_advisory_lock` alır. Kilit alınamazsa yeni kayıt açılmaz. Kilidi tutan JDBC bağlantısı kapanınca kilit serbest kalır.
3. `sp_create_run_record`, deney satırını `FOR UPDATE` ile kilitleyip yetkileri denetler, `CREATED` kaydını açar ve güncel değerleri `run_parameter_snapshots` tablosuna yazar. `SimulationRunService`, çalıştırmayı `RUNNING` yapar ve motoru bu snapshot'tan okuduğu değerlerle çağırır.
4. `saveResultsAndComplete` örnekleri, metrikleri ve `COMPLETED` geçişini tek JDBC transaction'ında kaydeder. Hesap veya sonuç kaydı hata verirse servis `FAILED` durumunu ve hata mesajını kaydetmeyi dener. Durum tetikleyicisi geçişleri `run_status_history` tablosuna yazar.

## 4. Yetkilendirme ve kalıcı veri

- **Hesaplar.** Kayıt sırasında sistemde yönetici yoksa `ADMIN`, varsa `RESEARCHER` rolü atanır. BCrypt parola doğrulaması kullanılır. Pasif hesap giriş yapamaz. Yönetici kendi hesabını pasife alamaz veya kendi yönetici rolünü düşüremez.
- **Deney ve paylaşım.** Her aktif hesap deney oluşturabilir. Explorer, sahip olunan veya kullanıcıyla paylaşılmış deneyleri listeler. Servislerin doğrudan deney okumasında yönetici, sahip veya üye yetkisi kabul edilir. `VIEW` okur, `RUN` okur ve çalıştırır, `EDIT` bunlara deney bilgisi ve parametre düzenlemeyi ekler. Sahip ve yönetici deney paylaşımını, arşivlemeyi ve silmeyi yönetebilir. Arşivli deney analiz için açılabilir. Deney bilgisi ve parametreleri düzenlenemez ve yeni çalıştırma başlatılamaz.
- **Çalıştırma yetkisi.** PostgreSQL'deki `sp_create_run_record` deney sahibine ve deneyde `RUN` veya `EDIT` yetkisi olan üyeye izin verir. Yönetici rolü tek başına bu kontrolü geçmez. Ad/not düzenleme ve tekil çalıştırma silme yetkisi yöneticiye, deney sahibine, çalıştırmayı başlatana veya `EDIT` üyesine tanınır.
- **Bağlantı ve transaction.** `DatabaseConnection`, bağlantı bilgilerini önce çalışma dizinindeki, ardından sınıf yolundaki `config.properties` dosyasından alır. DAO'lar bağlantıları işlem ömrüyle sınırlar ve parametreli sorgular için `PreparedStatement` kullanır. Deney oluşturma, parametre güncelleme, kalıcı deney silme ve sonuç kaydı gibi çok adımlı işlemler transaction ile yürütülür. Bir çalıştırma silindiğinde bağlı snapshot, örnek, metrik ve geçmiş kayıtlarını PostgreSQL temizler.

## 5. Fizik hesabı, örnekler ve dışa aktarma

`SimulationEngine` üç modeli destekler. [README'deki model tablosu](../README.md#desteklenen-simülasyon-modelleri) her modelin kodunu, parametrelerini ve metriklerini listeler.

- Zaman adımı pozitif olmalıdır. Seed, zaman adımının asgari değerini `0.001 s` olarak tanımlar. Düzgün ve sabit ivmeli harekette süre, 2B eğik atışta uçuş süresi kullanılarak hesaplanan adım sayısı `PhysicsModel.MAX_STEPS` ile 50.000 olarak sınırlandırılır.
- 2B eğik atış hava direnci olmadan hesaplanır. Başlangıç yüksekliği negatif olamaz, fırlatma hızı ile yerçekimi ivmesi pozitiftir ve atış açısı 0° ile 90° arasındadır. Uçuş süresi düşey hareket denkleminin yere ulaşılan kökünden hesaplanır.
- Grafikler seri başına en fazla 500 örnek çizer. Ham Veri ve CSV, veritabanında saklanan tüm örnekleri kullanır. CSV, UTF-8, virgül ayıracı ve noktalı ondalık biçimi kullanır. Dil tercihi sütun adlarını, metrik kodlarını ve birim sembollerini değiştirmez. `CsvExportService` önce hedef klasörde geçici dosyaya yazar, ardından bitmiş dosyayı hedefe taşır.

## 6. Test kapsamı

`pom.xml` JDK 25 derleme hedefini, `com.motuslab.MainApp` giriş noktasını ve JUnit Jupiter ile Surefire yapılandırmasını tanımlar. Proje kökünde `mvn test-compile` test kaynaklarını derler, `mvn test` testleri çalıştırır, `mvn javafx:run` uygulamayı açar.

| Test | Kapsam |
|---|---|
| `src/test/java/com/motuslab/simulation/SimulationEngineTest.java` | Düzgün doğrusal hareket, sabit ivmeli hareket, 2B eğik atış, bilinmeyen model, pozitif olmayan zaman adımı ve eksik parametre. |
| `src/test/java/com/motuslab/service/SimulationRunServiceTest.java` | DAO sahteleriyle meşgul deneyde yeni kayıt açılmaması ve düzenlenmiş güncel parametreler karşısında kaydedilmiş snapshot'ın kullanılması. |

Depodaki bu testler canlı PostgreSQL veya JavaFX sahnesi kullanmaz.
