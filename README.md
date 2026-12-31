# Eftv

**1 GB RAM'li Android TV'ler için hızlı, sade ve şık bir ana ekran.**

Eftv, ONVO / WhaleOS gibi az bellekli TV'lerde ağır kalan üretici arayüzünün yerine geçmek için yazıldı. Uygulamalarını, yarım kalan dizilerini ve önerilerini tek ekranda toplar. Reklam göstermez, hesap istemez, veri toplamaz.

![Eftv ana ekranı](docs/ana-ekran.webp)

| APK | Bellek | Boştayken | Android | Dil |
|---|---|---|---|---|
| 506 KB | yaklaşık 25 MB | saat değişimi dışında çizim yapmaz | 8.0 ve üstü | Türkçe, İngilizce |

**[Son sürümü indir](https://github.com/fatihegeli64-blip/tv-launcher/releases/latest)**

Bellek değeri Android TV emülatöründe ölçüldü. Ayrıntılar [performans](#performans) bölümünde.

**Bölümler:** [Özellikler](#özellikler) · [Kumanda](#kumanda) · [Ayarlar](#ayarlar) · [Kurulum](#kurulum) · [Varsayılan ana ekran](#varsayılan-ana-ekran) · [Sorun giderme](#sorun-giderme) · [Gizlilik ve izinler](#gizlilik-ve-izinler) · [Performans](#performans) · [Derleme](#derleme) · [Lisanslar](#lisanslar)

## Özellikler

### Ana ekran

- **Favori sırası.** Seçtiğin uygulamalar ana ekranda, elinin altında durur. İlk açılışta YouTube, Netflix, Prime Video, Disney+, Exxen, tabii gibi kurulu uygulamalar kendiliğinden dizilir, sonrasını sen düzenlersin.
- **Genişleyen kutu.** Üstüne geldiğin kutu büyür, içinde uygulamanın kendi TV afişi ya da adı görünür.
- **Renge uyan arka plan.** Dalgalar ve ışık, o an seçili uygulamanın renklerini alır.
- **Yumuşak açılış.** Uygulamayı açınca kutu büyüyüp ekranı kaplar, geri dönünce aynı yerine kapanır.
- **Son açılış bilgisi.** Uygulamanın adının altında en son ne zaman açtığın yazar.

### İçerikler ve "Senin için"

![Senin için satırı](docs/senin-icin.webp)

- **Uygulamanın kendi içerikleri.** Netflix'in üstündeyken Netflix'in, YouTube'un üstündeyken YouTube'un içerikleri büyük kartlarla üstte çıkar. Yukarı basıp uygulamaya girmeden doğrudan içeriği açarsın.
- **Senin için satırı.** Farklı uygulamalarda yarım kalan videoları ve önerileri bir araya getirir. Ne kadarını izlediğin kartın altındaki çizgide görünür.
- **İstemezsen kapanır.** Ayarlar'dan kapatınca kartların hepsi gider, sade ana ekran kalır.

İçerikleri uygulamalar kendileri paylaşır (Android TV'nin ortak içerik listesi). Hiç paylaşmayan bir uygulamada kartların yerinde uygulamanın adı görünür.

### Girişler satırı

"Senin için" satırının altında, TV'nin girişlerine kısayollar çıkar: **Canlı TV**, **HDMI 1-2-3**, **AV**. Seçince TV o girişe geçer; canlı TV kısayolu TV'nin kendi yayın uygulamasını açar.

- Satırda yalnızca TV'nin Android'e bildirdiği girişler görünür. Üretici bir girişi bildirmiyorsa o kutu hiç çıkmaz.
- Çalışmayan ya da kullanmadığın bir girişi **basılı tutup Gizle** diyerek satırdan kaldırabilirsin; Ayarlar > Gizli girişler'den geri gelir.
- Tüm satırı **Ayarlar > Girişler satırı**'ndan kapatabilirsin.

Bazı TV yazılımları girişi dışarıdan açtırmaz; o TV'lerde kısayol basınca bir şey olmayabilir. Giriş seçimi her zaman TV'nin kendi kumandasından da yapılabilir.

### Arka planlar

![Fotoğraflı ana ekran](docs/fotograf.webp)

Ayarlar > Arka plan bölümünde 17 seçenek var. Seçtiğin hemen ekrana gelir:

- **Dalgalar** (varsayılan): seçili uygulamanın rengini alır.
- **10 fotoğraf:** Samanyolu, Dağda gece, Sahil, Vadi, Yeşil tepeler, Sisli dağ, Yalnız ağaç, Uzaydan Dünya, Yağmurlu cam, Şehir ışıkları.
- **6 düz renk:** Lacivert, Petrol, Mor, Bordo, Kömür, Siyah.

![Fotoğraflar ve düz renkler](docs/arka-planlar.webp)

Fotoğraflarda yazıların durduğu yerler önceden koyulaştırıldı. Her arka planın dört temada da okunaklı olduğunu otomatik testler denetler.

### Temalar

Dört renk teması var: **Derin**, **Kor**, **Yosun** ve **Gece**. Hepsi her arka planla birlikte kullanılabilir.

![Derin, Kor, Yosun ve Gece temaları](docs/temalar.webp)

### Arama

![Arama ekranı](docs/arama.webp)

- Uygulama ve içerik adlarında aynı anda arar.
- Türkçe harfleri ayırt etmez: "gain" yazınca "GAİN" de çıkar.
- Sonuç vermeyecek harfler sönük görünür, boşuna basmazsın.
- Arama boşken son açtığın uygulamalar listelenir.
- Klavye ya da telefon kumandası bağlıysa doğrudan yazabilirsin.
- TV'nin kendi araması varsa aynı kelimeyi ona da gönderebilirsin.

### Tüm uygulamalar ve düzenleme

| Tüm uygulamalar | Uygulama menüsü |
|---|---|
| ![Tüm uygulamalar](docs/uygulamalar.webp) | ![Uygulama menüsü](docs/menu.webp) |

TV ve telefon uygulamalarının hepsi tek ızgarada, alfabetik sırada. Bir uygulamanın üstünde **Tamam'ı basılı tutunca** menüsü açılır:

- Aç
- Yerini değiştir (ana ekrandaki uygulamalarda)
- Ana ekrana ekle ya da ana ekrandan kaldır
- Gizle (Ayarlar > Gizli uygulamalar'dan geri gelir)
- Uygulama bilgisi
- Uygulamayı kaldır (sistem uygulamalarında görünmez)

### Bekleme ekranı

![Bekleme ekranı](docs/bekleme.webp)

3 dakika dokunulmazsa büyük bir saat gelir. Panelde iz bırakmasın diye dakikada bir yer değiştirir. Dalgalar seçiliyse arka planın rengi de değişir.

### Bağlantı göstergesi

Sağ üstteki ağ simgesinin yanında bağlıyken **yeşil**, bağlantı yokken **kırmızı** nokta durur. Üstüne basınca ağ ayarları açılır.

### Çökme koruması

Ana ekran sürekli çökerse TV kullanılamaz hale gelir. Eftv bunu önlemek için bir dakika içindeki ikinci çökmede bozulmuş olabilecek önbelleği siler. Üçüncüde sonraki açılışı içerik kartları olmadan yapar. Favorilerine ve varsayılan ana ekran seçimine dokunmaz.

### Eftv'nin karışmadıkları

Kanallar, uydu arama, görüntü ve ses ayarları TV'nin kendi yazılımında kalır. Eftv girişlere yalnızca kısayol verir (bkz. [Girişler satırı](#girişler-satırı)); girişe geçme işini TV'nin kendisi yapar. Eftv uygulamaları gösterir, sıralar ve açar.

## Kumanda

| Tuş | Ne yapar |
|---|---|
| Yön tuşları | Gezinir |
| Tamam | Açar ya da seçer |
| Tamam (basılı tut) | Uygulama menüsünü açar |
| Menü | Uygulama menüsünü açar; seçili uygulama yoksa Ayarlar'ı |
| Ara | Eftv'nin aramasını açar |
| Geri | Paneli ya da aramayı kapatır, sonra sıranın başına döner |

TV, HDMI, kaynak, kanal, ses ve üreticiye özel tuşlar her durumda TV'ye kalır. Dokunmatik ekran ve fare de desteklenir.

## Ayarlar

Sağ üstteki **Ayarlar** düğmesinden:

| Ayar | Ne işe yarar |
|---|---|
| Tema | Derin, Kor, Yosun, Gece |
| Arka plan | Dalgalar, fotoğraf ya da düz renk |
| Varsayılan ana ekran | Ana Ekran tuşunun hangi uygulamayı açtığını gösterir, Android'in seçim ekranını açar |
| HOME tuşu Eftv'yi açsın | TV varsayılan ana ekranı değiştirmeye izin vermiyorsa HOME tuşunu Eftv'ye bağlar. Varsayılan: kapalı |
| TV açılınca Eftv gelsin | TV tam kapanıp açılınca (fiş ya da yeniden başlatma) Eftv'yi bir kez öne getirir. Uykudan uyanınca değil; izlenen canlı TV'yi kaplamaz. Varsayılan: kapalı |
| TV ayarları | TV'nin kendi ayarları: görüntü, ses, hesaplar |
| Ağ ayarları | Wi-Fi ve kablo ayarları |
| Belleği temizle | Arkada bekleyen uygulamaları kapatır; satırda boş ve toplam bellek yazar |
| Uygulama açarken temizle | Her uygulama açılışında aynısını kendiliğinden yapar. Varsayılan: kapalı |
| Animasyonlar | Kapatınca geçişler anında olur |
| Senin için satırı | Üstteki içerik kartlarını ve "Senin için" satırını açar ya da kapatır |
| Girişler satırı | Canlı TV, HDMI ve AV kısayollarını gösterir ya da gizler |
| Gizli girişler | Basılı tutup gizlediğin girişleri geri getirir (yalnızca gizli giriş varsa görünür) |
| Bekleme ekranı | 3 dakika sonra gelen büyük saat |
| Gizli uygulamalar | Gizlediklerini geri getirir |
| TV'nin kendi arayüzünü aç | Üreticinin ana ekranına bir kez gider |

![Arka plan seçimi](docs/arka-plan-secimi.webp)

## Kurulum

### Doğrudan TV'de

1. APK'yı [sürümler sayfasından](https://github.com/fatihegeli64-blip/tv-launcher/releases/latest) TV'ye indir ya da USB bellekle taşı.
2. TV'nin dosya yöneticisinden aç. TV sorarsa bu kaynaktan yüklemeye izin ver.
3. Eftv'yi uygulama listesinden bir kez aç.
4. İçerik kartları için **Ayarlar > Senin için satırı**'nı aç, çıkan izni onayla.

Yeni sürümü de aynı şekilde eskisinin üstüne kur; ayarların ve sıralaman korunur.

### Bilgisayardan, adb ile

[adb](https://developer.android.com/tools/releases/platform-tools) kurulu olmalı, TV ile bilgisayar aynı ağda olmalı.

1. TV'de **Ayarlar > Hakkında** bölümünde **Yapı numarası**na 7 kez bas. Açılan **Geliştirici seçenekleri**nde **USB hata ayıklama** ya da **Ağ üzerinden hata ayıklama**yı aç. Menü adları modele göre değişebilir.
2. TV'nin IP adresine **Ayarlar > Ağ** bölümünden bak.
3. Bilgisayarda çalıştır:

   ```sh
   scripts/kur.sh 192.168.1.50 eftv.apk      # Linux, macOS
   scripts\kur.bat 192.168.1.50 eftv.apk     # Windows
   ```

4. TV'de çıkan izin penceresini onayla.

Betik uygulamayı kurar, içerik listesinin iznini verir ve uygulamayı önceden makine koduna derler. Varsayılan ana ekranı yalnızca sorup onayını alınca değiştirir. İşin bitince TV'de hata ayıklamayı kapat.

## Varsayılan ana ekran

Ana Ekran (HOME) tuşunun Eftv'yi açması için üç yol var. ONVO / WhaleOS'ta doğrudan üçüncüye geç.

**1. TV'nin menüsünden:** Eftv > Ayarlar > **Varsayılan ana ekran**. Açılan listede Eftv'yi seç, **Varsayılan olarak ayarla** de.

**2. Menü işe yaramazsa adb ile:** Bilgisayardan (komutun başına `adb shell` ekleyerek) ya da telefondaki bir adb uygulamasının kabuk (shell) bölümünden:

```sh
cmd package set-home-activity tv.dalga.launcher/.Home
```

Olup olmadığını şununla kontrol et. Son satırda `tv.dalga.launcher/.Home` yazmalı:

```sh
cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
```

Bazı TV yazılımları seçimi kabul edip uygulamaz; o zaman satırda "Seçildi ama TV uygulamıyor" yazar. "TV değiştirmeye izin vermiyor" yazıyorsa TV, uygulamaların ana ekran kaydını siliyor demektir ve ilk iki yol çalışmaz.

**3. TV izin vermiyorsa HOME tuşunu bağla:** Ayarlar > **HOME tuşu Eftv'yi açsın**. Bunun için bir kez **erişilebilirlik izni** gerekir:

- TV'nin erişilebilirlik listesinde Eftv görünüyorsa oradan aç.
- Görünmüyorsa (WhaleOS'ta görünmüyor) bu komutları adb kabuğunda çalıştır. Açık olan başka erişilebilirlik servislerine dokunmaz:

```sh
P=tv.dalga.launcher/tv.dalga.launcher.HomeKeyService
a=$(settings get secure enabled_accessibility_services)
case "$a" in null|"") n=$P;; *HomeKeyService*) n=$a;; *) n=$a:$P;; esac
settings put secure enabled_accessibility_services $n
settings put secure accessibility_enabled 1
```

HOME'a kısa basınca Eftv, basılı tutunca TV'nin kendi ekranı açılır. **TV açılınca Eftv gelsin** ayarı da aynı izni kullanır; yalnızca TV tam kapanıp açıldığında (fiş ya da yeniden başlatma) Eftv'yi bir kez getirir, uykudan uyanınca değil, böylece izlediğin canlı TV'yi kaplamaz. İkisi de kapalı gelir. Bunların dışında Eftv kendini öne getirmez, diğer tuşlara karışmaz ve ekranda ne olduğunu göremez. Telefondaki kumanda uygulamalarının gönderdiği HOME yakalanmayabilir, TV'nin kendi kumandasını kullan.

> **ONVO / WhaleOS 10:** Android 13'lü bir ONVO'da ilk iki yol çalışmadı: TV, Eftv'nin de başka bir ana ekran uygulamasının da kaydını sildi. HOME tuşunu bağlama yolu aynı TV'de küçük bir deneme uygulamasıyla çalıştı.

### Geri dönmek

- **Bir kerelik:** Ayarlar > TV'nin kendi arayüzünü aç. HOME tuşu Eftv'ye bağlıysa HOME'u basılı tutmak da yeter.
- **Kalıcı:** Ayarlar > Varsayılan ana ekran bölümünden TV'nin arayüzünü seç ya da **HOME tuşu Eftv'yi açsın**'ı kapat.
- **Tamamen:** Eftv'yi TV'nin uygulama ayarlarından ya da `adb uninstall tv.dalga.launcher` ile kaldır. TV'nin kendi arayüzü silinmediği için geri gelir.

TV'nin kendi arayüzünü `pm disable` ile kapatma: Eftv açılmazsa TV ana ekransız kalır.

## Sorun giderme

| Sorun | Çözüm |
|---|---|
| Gezinirken takılıyor | Önce **Senin için satırı**'nı, yetmezse **Animasyonlar**'ı kapat. Fotoğraf ve düz renk, dalgalardan hafiftir |
| İçerik kartları görünmüyor | **Senin için satırı** açık mı bak, izni onayla. O uygulama içerik paylaşmıyor da olabilir |
| Ana Ekran tuşu TV'nin arayüzünü açıyor | [Varsayılan ana ekran](#varsayılan-ana-ekran) bölümündeki yolları sırayla dene. **HOME tuşu Eftv'yi açsın** satırında "İzin yok" yazıyorsa izin komutunu yeniden çalıştır. Başka bir ana ekran uygulamasının HOME tuşunu yakalayan ayarı açıksa kapat |
| Bir uygulama listede yok | Ayarlar > **Gizli uygulamalar**'a bak |
| "Uygulama yüklenmedi" diyor | APK başka bir anahtarla imzalanmış olabilir. [Sürümler sayfasındakini](https://github.com/fatihegeli64-blip/tv-launcher/releases/latest) kullan. Yine olmazsa eskisini kaldırıp yeniden kur; ayarlar sıfırlanır |
| Uygulamanın kendisi (Netflix, YouTube) içinde takılıyor | **Uygulama açarken temizle**'yi dene. Eftv yalnızca ana ekranı hızlandırır |

## Gizlilik ve izinler

Eftv'de reklam, hesap ve kullanım takibi yok. İnternete yalnızca içerik afişlerini indirmek için bağlanır.

| İzin | Neden |
|---|---|
| TV içerik listesi (`READ_TV_LISTINGS`) | Uygulamaların paylaştığı içerikler: üstteki kartlar ve "Senin için" satırı. Kanal okumak için kullanılmaz. Vermezsen ikisi de görünmez |
| İnternet | İçerik afişlerini indirmek |
| Ağ durumu | Yeşil ya da kırmızı bağlantı noktası |
| Arka plan süreçlerini kapatma | "Belleği temizle" ve "Uygulama açarken temizle" |
| Erişilebilirlik servisi (isteğe bağlı) | Yalnızca HOME tuşunu Eftv'ye bağlamak ve TV açılınca Eftv'yi getirmek için. Sen izin vermedikçe çalışmaz; ekran içeriğini okuma yetkisi istemez |
| Uygulama kaldırma isteği | Uygulama menüsündeki kaldırma; onayı Android sorar |

Bütün paketleri görme izni (`QUERY_ALL_PACKAGES`) istenmez. Eftv yalnızca açılabilen uygulamaları ve ana ekranları görür.

## Performans

| Karar | Kazanç |
|---|---|
| Hiç kütüphane yok (Compose, Leanback, AndroidX, Glide) | Küçük APK, az sınıf yüklenir. Boyutun yaklaşık 330 KB'ı fotoğraflar |
| Bütün ekran tek `View` ([HomeView](app/src/main/java/tv/dalga/launcher/HomeView.kt)) | Layout ve inflate maliyeti yok |
| Blur, ışık ve dalgalar 384x216'lık tek görsele işlenir ([Backdrop](app/src/main/java/tv/dalga/launcher/Backdrop.kt)) | GPU arka plan için tek doku çizer |
| Fotoğraf bir kez yüklenir, perdesi dosyanın içindedir ([Wallpaper](app/src/main/java/tv/dalga/launcher/Wallpaper.kt)) | Gezinirken arka plan yeniden üretilmez |
| Kartlar hazır boyutta diske yazılır, bellekte en çok 10 MB ([Art](app/src/main/java/tv/dalga/launcher/Art.kt)) | İkonlar her açılışta paketlerden okunmaz |
| Kareler yetişmezse parıltı, kenar ışığı ve derinlik kayması kendiliğinden kapanır | Zayıf GPU'da hareket öncelikli kalır |
| Uygulama listesi diskten gelir, tarama arkadan yapılır | İlk karede dolu ekran |
| Ekran durağanken kare çizilmez | Boştayken işlemci ve GPU kullanılmaz |

**Ölçümler (emülatör):**

- **Bellek:** Android 13'te hem dalgalarla hem fotoğrafla yaklaşık 25 MB, 1 GB RAM'li Android 9'da 21-24 MB. Grafik belleği bu sayılara dahil değil; fotoğraf orada yaklaşık 3,5 MB yer tutar.
- **Kare süresi:** Aynı gezinmede ortanca değer dalgalarla 139-142 ms, fotoğrafla 100-110 ms, düz renkle 101 ms. Emülatörde ekran kartı olmadığı için süreler gerçek TV'yi yansıtmaz, yalnızca aralarındaki oran anlamlıdır.

Gerçek ONVO ölçümü henüz yok.

## Derleme

Android SDK 35 ve JDK 17 veya üstü gerekir.

```sh
./gradlew :app:assembleRelease      # app/build/outputs/apk/release/app-release.apk
./gradlew :app:testDebugUnitTest    # testler; ekran görüntüleri app/build/shots altına yazılır
```

Her gönderimde GitHub Actions testleri çalıştırır; APK ve ekran görüntüleri çalışmanın sayfasından indirilir.

### İmza

Sürümler sayfasındaki APK'lar Eftv'nin kalıcı anahtarıyla imzalıdır. İndirdiğin dosyayı `apksigner verify --print-certs` ile kontrol edebilirsin:

```
CN=Eftv
SHA-256: 42e99a157ace4d6f235d1b80fa73aae594866636b96282ec50d353cb74ee39d9
```

Yeni sürüm `EFTV_SIFRE=... scripts/imzala.sh eftv-imza.p12 eftv.apk` ile imzalanır. Anahtar dosyası ve şifresi depoda yoktur ve hiçbir zaman eklenmemelidir. İkisi kaybolursa yeni sürümler eskisinin üstüne kurulamaz.

`./gradlew` ile kendi derlediğin ya da GitHub Actions'tan indirdiğin APK geçici bir anahtar taşır, sürümler sayfasındakinin üstüne kurulmaz. Önce kurulu olanı kaldırman gerekir.

Paket adı (`tv.dalga.launcher`) uygulamanın eski adından kalma. Değişseydi yeni sürüm eskisinin üstüne kurulmazdı.

Belgeler: [ONVO test planı](docs/onvo-test-plani.md) · [1.5 test raporu](docs/test-raporu-1.5.md)

Ekran görüntüleri projenin kendi çizim koduyla, örnek uygulama ve içeriklerle üretildi. Arka plan seçimi görüntüsü Android 13 TV emülatöründen alındı.

## Lisanslar

Yazı tipleri [Bricolage Grotesque](licenses/BricolageGrotesque-OFL.txt) ve [Instrument Sans](licenses/InstrumentSans-OFL.txt), SIL Open Font License 1.1 ile dağıtılır.

Arka plan fotoğrafları [ubuntu-mate-artwork](https://github.com/ubuntu-mate/ubuntu-mate-artwork) paketinden, [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) ile. 1280x720'ye küçültüldü ve yazıların okunması için koyulaştırıldı; değiştirilmiş halleri ve bunları gösteren ekran görüntüleri de aynı lisansla dağıtılır.

| Dosya (`res/drawable-nodpi`) | Fotoğraf |
| --- | --- |
| `photo_milkyway` | Kristopher Roller, 2016 |
| `photo_ridge` | Štefan Štefančík, 2016 |
| `photo_beach` | Nattu Adnan, 2017 |
| `photo_valley` | Tommy Lisbin, 2017 |
| `photo_highland` | Andrew Ridley, 2015 |
| `photo_mist` | Matteo Botto, 2015 |
| `photo_tree` | Johann Siemens, 2014 |
| `photo_earth` | NASA, 2015 |
| `photo_rain` | Gabriele Diwald, 2017 |
| `photo_bokeh` | Sebastian Muller, 2013 |
