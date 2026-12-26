# Dalga

1 GB RAM'li Android TV'ler (Onvo / Whale OS gibi) için ana ekran uygulaması. TV'nin ağır arayüzünün yerine geçer.

![Ana ekran](docs/ana-ekran.webp)

| Senin için | Tüm uygulamalar |
|---|---|
| ![Senin için satırı](docs/senin-icin.webp) | ![Tüm uygulamalar](docs/uygulamalar.webp) |
| **Bekleme ekranı** | **Uygulama menüsü** |
| ![Bekleme ekranı](docs/bekleme.webp) | ![Uygulama menüsü](docs/menu.webp) |

Görüntüler projenin kendi çizim koduyla, örnek uygulama ve içeriklerle üretildi.

## Neler var

- **Ana ekran sırası:** Odaklanan kutu genişler, uygulamanın TV afişi ya da adı görünür. Arka plandaki ışık ve dalgalar o uygulamanın renklerini alır.
- **Senin için:** Yarım kalan videolar ve uygulamaların önerileri, afişleriyle. Uygulamalar bunları Android TV'nin ortak içerik listesine yazar. Hiçbiri yazmıyorsa satır görünmez.
- **Uygulama açılışı:** Kutu büyüyüp ekranı kaplar, uygulamadan dönünce yerine kapanır.
- **Bekleme ekranı:** 3 dakika dokunulmazsa büyük saat gelir. Dakikada bir yer değiştirir, arka planın rengi de değişir.
- **Girişler:** Canlı TV ve HDMI girişleri. TV bunları Android'e bildirmiyorsa satır hiç görünmez.
- **Tüm uygulamalar:** TV ve telefon uygulamaları tek ızgarada.
- **Uygulama menüsü:** Tamam tuşunu basılı tut. Taşı, ana ekrana ekle veya kaldır, gizle, uygulamayı kaldır.
- **Ayarlar:** Dört tema (Derin, Kor, Yosun, Gece), bellek temizleme, "Senin için" satırını, bekleme ekranını ve animasyonları kapatma.
- Türkçe ve İngilizce.

## Kurulum

Bilgisayarda [adb](https://developer.android.com/tools/releases/platform-tools) kurulu olmalı, TV ile bilgisayar aynı ağda olmalı.

1. TV'de **Ayarlar > Hakkında** bölümünde **Yapı numarası**na 7 kez bas. Açılan **Geliştirici seçenekleri**nde **USB hata ayıklama** ya da **Ağ üzerinden hata ayıklama**yı aç. Menü adları modele göre değişebilir.
2. TV'nin IP adresine **Ayarlar > Ağ** bölümünden bak.
3. Bilgisayarda çalıştır:

   ```sh
   scripts/kur.sh 192.168.1.50 dalga.apk      # Linux, macOS
   scripts\kur.bat 192.168.1.50 dalga.apk     # Windows
   ```

4. TV'de çıkan izin penceresini onayla.

Yeni sürüme geçerken de aynı komutu çalıştır; ayarlar ve ana ekran sırası korunur.

Betik uygulamayı kurar, "Senin için" satırının iznini verir, önceden makine koduna derler ve varsayılan ana ekran yapar. TV kendi arayüzünde ısrar ederse **Ana ekran koruması**nı da açar.

### Ana ekran koruması

Bazı TV'lerin kendi launcher'ı yüksek öncelikle kayıtlıdır: sistem Dalga'yı varsayılan yapmayı kabul eder ama Ana Ekran tuşu yine eski arayüzü açar. Koruma, o arayüz açıldığı anda Dalga'yı öne getiren küçük bir erişilebilirlik servisidir. Yalnızca TV'nin ana ekranının açılıp açılmadığına bakar, ekran içeriğini okumaz.

Elle açmak için: Dalga'da **Ayarlar > Ana ekran koruması**, sonra **Dalga ana ekran koruması**.

### İzinler

| İzin | Neden |
|---|---|
| Uygulama listesi | Uygulamaları göstermek ve açmak |
| TV içerik listesi (`READ_TV_LISTINGS`) | "Senin için" satırı. Vermezsen satır görünmez |
| İnternet | "Senin için" afişlerini indirmek. Dalga başka hiçbir yere bağlanmaz ve veri göndermez |

### Geri dönmek

TV'nin arayüzüne bir kez bakmak için **Ayarlar > TV'nin kendi arayüzünü aç**. Tamamen geri dönmek için:

```sh
adb uninstall tv.dalga.launcher
```

TV'nin kendi arayüzü silinmediği için kaldırınca otomatik geri gelir. `pm disable` ile onu kapatmanı önermem: Dalga açılmazsa TV ana ekransız kalır.

## Derleme

Android SDK 35 ve JDK 17 veya üstü gerekir.

```sh
./gradlew :app:assembleRelease      # app/build/outputs/apk/release/app-release.apk
./gradlew :app:testDebugUnitTest    # testler; ekran görüntüleri app/build/shots altına yazılır
```

`release` sürümü debug anahtarıyla imzalanır. Başka bir bilgisayarda derlenen APK'nın imzası farklı olur ve eskisinin üstüne kurulmaz; önce eskisini kaldır ya da `app/build.gradle.kts` içinde kendi anahtarını tanımla.

## Neden akıcı

| Karar | Kazanç |
|---|---|
| Compose, Leanback, AndroidX, Glide yok | APK yaklaşık 160 KB, az sınıf yüklenir |
| Bütün ekran tek `View` ([HomeView](app/src/main/java/tv/dalga/launcher/HomeView.kt)) | Layout ve inflate maliyeti yok, çizimde bellek ayrılmaz |
| Blur, ışık ve dalgalar 384x216'lık tek görsele işlenir ([Backdrop](app/src/main/java/tv/dalga/launcher/Backdrop.kt)) | GPU arka plan için tek doku çizer |
| Kartlar hazır boyutta diske yazılır, bellekte en çok 10 MB ([Art](app/src/main/java/tv/dalga/launcher/Art.kt)) | İkonlar her açılışta paketlerden okunmaz |
| Cam yüzeyler aynı bulanık görselle doldurulur | Gerçek blur hesaplanmaz, ek bellek gerekmez |
| Kareler yetişmezse parıltı, kenar ışığı ve derinlik kayması kendiliğinden kapanır | Zayıf GPU'da hareket akıcı kalır |
| Uygulama listesi diskten gelir, tarama arkadan yapılır | İlk karede dolu ekran |
| Ekran durağanken kare çizilmez | Boştayken işlemci ve GPU kullanılmaz |

1 GB RAM'li Android 9 TV emülatöründe (720p) bellek kullanımı 21-24 MB ölçüldü; bunun yaklaşık 15 MB'ı yalnızca Dalga'ya ait, kalanı sistemle paylaşılan sayfalar. Emülatörün grafik belleği bu sayıya dahil değildir.

## Lisanslar

Yazı tipleri [Bricolage Grotesque](licenses/BricolageGrotesque-OFL.txt) ve [Instrument Sans](licenses/InstrumentSans-OFL.txt), SIL Open Font License 1.1 ile dağıtılır.
