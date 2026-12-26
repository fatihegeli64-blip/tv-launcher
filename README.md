# Eftv

1 GB RAM'li Android TV'ler (ONVO / WhaleOS gibi) için ana ekran uygulaması: uygulamaları gösterir, sıralar ve açar.

HDMI, canlı TV, uydu, kanallar ve görüntü ayarları TV'nin kendi yazılımında kalır; Eftv bunlara karışmaz.

![Ana ekran](docs/ana-ekran.webp)

| Senin için | Tüm uygulamalar |
|---|---|
| ![Senin için satırı](docs/senin-icin.webp) | ![Tüm uygulamalar](docs/uygulamalar.webp) |
| **Arama** | **Uygulama menüsü** |
| ![Arama](docs/arama.webp) | ![Uygulama menüsü](docs/menu.webp) |

Görüntüler projenin kendi çizim koduyla, örnek uygulama ve içeriklerle üretildi.

## Neler var

- **Ana ekran sırası:** Odaklanan kutu genişler, uygulamanın TV afişi ya da adı görünür. Arka plandaki ışık ve dalgalar o uygulamanın renklerini alır.
- **Üst bölüm:** Hangi uygulamanın üstündeysen onun içerikleri büyük kartlarla görünür. Yukarı basıp doğrudan içeriği açabilirsin.
- **Senin için:** Yarım kalan videolar ve uygulamaların önerileri, afişleriyle. Üst bölüm gibi bu satır da Android TV'nin ortak içerik listesinden gelir; listeyi uygulamalar doldurur. İçerik paylaşmayan uygulamada üstte uygulamanın adı görünür.
- **Arama:** Uygulama ve içerik adlarında, Türkçe harfleri ayırt etmeden arar. Sonuç vermeyecek harfler sönük görünür.
- **Uygulama açılışı:** Kutu büyüyüp ekranı kaplar, uygulamadan dönünce yerine kapanır.
- **Bekleme ekranı:** 3 dakika dokunulmazsa büyük saat gelir. Dakikada bir yer değiştirir, arka planın rengi de değişir.
- **Kumanda:** Eftv yalnızca yön tuşları, Tamam, Geri, Menü ve Ara'yı kullanır. TV, HDMI, kaynak, kanal, ses ve üreticiye özel tuşlar her durumda TV'ye kalır.
- **Tüm uygulamalar:** TV ve telefon uygulamaları tek ızgarada.
- **Uygulama menüsü:** Tamam tuşunu basılı tut. Taşı, ana ekrana ekle veya kaldır, gizle, uygulamayı kaldır.
- **Arka plan:** Ayarlar, Arka plan. Seçili uygulamanın rengini alan dalgalar (varsayılan), on fotoğraf (Samanyolu, dağ, sahil, tepeler, uzaydan Dünya...) ya da altı düz renk.
- **Ayarlar:** Dört tema (Derin, Kor, Yosun, Gece), varsayılan ana ekran seçimi, bellek temizleme, "Senin için" satırını, bekleme ekranını ve animasyonları kapatma.
- **Çökme koruması:** Bir dakika içinde ikinci çökmede önbellek silinir, üçüncüde sonraki açılış uygulamalardan gelen içerikler olmadan yapılır. Varsayılan ana ekran tercihine dokunulmaz.
- Türkçe ve İngilizce.

## Kurulum

Bilgisayarda [adb](https://developer.android.com/tools/releases/platform-tools) kurulu olmalı, TV ile bilgisayar aynı ağda olmalı.

1. TV'de **Ayarlar > Hakkında** bölümünde **Yapı numarası**na 7 kez bas. Açılan **Geliştirici seçenekleri**nde **USB hata ayıklama** ya da **Ağ üzerinden hata ayıklama**yı aç. Menü adları modele göre değişebilir.
2. TV'nin IP adresine **Ayarlar > Ağ** bölümünden bak.
3. Bilgisayarda çalıştır:

   ```sh
   scripts/kur.sh 192.168.1.50 eftv.apk      # Linux, macOS
   scripts\kur.bat 192.168.1.50 eftv.apk     # Windows
   ```

4. TV'de çıkan izin penceresini onayla.

Yeni sürüme geçerken de aynı komutu çalıştır; ayarlar ve ana ekran sırası korunur.

Betik uygulamayı kurar, içerik listesinin iznini verir ve uygulamayı önceden makine koduna derler. Varsayılan ana ekranı yalnızca sorup onayını alınca değiştirir.

### Varsayılan ana ekran

**Eftv > Ayarlar > Varsayılan ana ekran** satırı şu an hangi uygulamanın seçili olduğunu gösterir ve Android'in kendi seçim ekranını açar. Seçimi sen yaparsın; Eftv kendini zorla öne getirmez ve erişilebilirlik servisi kullanmaz.

Bazı TV yazılımları bu seçimi kısıtlar: ayar ekranı bulunmayabilir ya da Ana Ekran tuşu seçime rağmen üreticinin arayüzünü açabilir. Eftv bunu aşmaya çalışmaz, satırda "Seçildi ama TV uygulamıyor" yazar. Kendi TV'nde nasıl davrandığını [test planıyla](docs/onvo-test-plani.md) kontrol edebilirsin.

### İzinler

| İzin | Neden |
|---|---|
| TV içerik listesi (`READ_TV_LISTINGS`) | Üst bölümdeki kartlar ve "Senin için" satırı: uygulamaların paylaştığı içerikler. Kanal okumak için kullanılmaz. Vermezsen ikisi de görünmez |
| İnternet | İçerik afişlerini indirmek. Eftv başka hiçbir yere bağlanmaz ve veri göndermez |
| Ağ durumu | Üst çubuktaki yeşil ya da kırmızı nokta |
| Arka plan süreçlerini kapatma | Ayarlar'daki "Belleği temizle" |
| Uygulama kaldırma isteği | Uygulama menüsündeki kaldırma; onayı Android sorar |

Eftv bütün paketleri görme izni (`QUERY_ALL_PACKAGES`) istemez, yalnızca açılabilen uygulamaları ve ana ekranları görür.

### Geri dönmek

TV'nin arayüzüne bir kez bakmak için **Ayarlar > TV'nin kendi arayüzünü aç**. Ana Ekran tuşunu ona geri vermek için **Ayarlar > Varsayılan ana ekran**. Tamamen kaldırmak için TV'nin uygulama ayarlarını ya da şu komutu kullan:

```sh
adb uninstall tv.dalga.launcher
```

Paket adı uygulamanın eski adından kalma; değişseydi yeni sürüm eskisinin üstüne kurulmazdı. TV'nin kendi arayüzü silinmediği için kaldırınca otomatik geri gelir. `pm disable` ile onu kapatmanı önermem: Eftv açılmazsa TV ana ekransız kalır.

## Derleme

Android SDK 35 ve JDK 17 veya üstü gerekir.

```sh
./gradlew :app:assembleRelease      # app/build/outputs/apk/release/app-release.apk
./gradlew :app:testDebugUnitTest    # testler; ekran görüntüleri app/build/shots altına yazılır
```

Her gönderimde GitHub Actions testleri çalıştırır; APK ve ekran görüntüleri çalışmanın sayfasından indirilir.

`release` sürümü debug anahtarıyla imzalanır. Başka bir bilgisayarda derlenen APK'nın imzası farklı olur ve eskisinin üstüne kurulmaz; önce eskisini kaldır ya da `app/build.gradle.kts` içinde kendi anahtarını tanımla.

## Neden akıcı

| Karar | Kazanç |
|---|---|
| Compose, Leanback, AndroidX, Glide yok | APK yaklaşık 180 KB, az sınıf yüklenir |
| Bütün ekran tek `View` ([HomeView](app/src/main/java/tv/dalga/launcher/HomeView.kt)) | Layout ve inflate maliyeti yok, çizimde bellek ayrılmaz |
| Blur, ışık ve dalgalar 384x216'lık tek görsele işlenir ([Backdrop](app/src/main/java/tv/dalga/launcher/Backdrop.kt)) | GPU arka plan için tek doku çizer |
| Kartlar hazır boyutta diske yazılır, bellekte en çok 10 MB ([Art](app/src/main/java/tv/dalga/launcher/Art.kt)) | İkonlar her açılışta paketlerden okunmaz |
| Cam yüzeyler aynı bulanık görselle doldurulur | Gerçek blur hesaplanmaz, ek bellek gerekmez |
| Kareler yetişmezse parıltı, kenar ışığı ve derinlik kayması kendiliğinden kapanır | Zayıf GPU'da hareket akıcı kalır |
| Uygulama listesi diskten gelir, tarama arkadan yapılır | İlk karede dolu ekran |
| Ekran durağanken kare çizilmez | Boştayken işlemci ve GPU kullanılmaz |

1 GB RAM'li Android 9 TV emülatöründe (720p) bellek kullanımı 21-24 MB ölçüldü; bunun yaklaşık 15 MB'ı yalnızca Eftv'ye ait, kalanı sistemle paylaşılan sayfalar. Emülatörün grafik belleği bu sayıya dahil değildir.

## Lisanslar

Yazı tipleri [Bricolage Grotesque](licenses/BricolageGrotesque-OFL.txt) ve [Instrument Sans](licenses/InstrumentSans-OFL.txt), SIL Open Font License 1.1 ile dağıtılır.

Arka plan fotoğrafları [ubuntu-mate-artwork](https://github.com/ubuntu-mate/ubuntu-mate-artwork) paketinden, [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/) ile. 1280x720'ye küçültüldü ve yazıların okunması için koyulaştırıldı; değiştirilmiş halleri de aynı lisansla dağıtılır.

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
