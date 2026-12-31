# ONVO test planı (Android 13, WhaleOS)

Buradaki adımlar **TV'de elle** yapılır. "Sonuç" sütununu sen doldur.

## Başlamadan

1. TV'nin model adını ve Android sürümünü yaz: **Ayarlar > Hakkında**.
2. Bu listedeki bir adım takılırsa ekranın fotoğrafını çek ve hangi adım olduğunu not et.
3. TV'nin kendi arayüzü silinmez ya da kapatılmaz. Her an **Eftv > Ayarlar > TV'nin kendi arayüzünü aç** ile oraya geçebilirsin.

## 1. Kurulum

| # | Yapılacak | Beklenen | Sonuç |
|---|---|---|---|
| 1.1 | `eftv-2.0.apk`'yı eskisinin üstüne kur | "Uygulama yüklendi"; imza ya da sürüm hatası çıkmaz | |
| 1.2 | Eftv'yi uygulama listesinden aç | Ana ekran gelir; favoriler, sıra, gizliler ve tema eskisi gibidir | |
| 1.3 | Android **Ayarlar > Erişilebilirlik**'e bak | Eftv listede olabilir ama kapalıdır; başka servis açıksa hâlâ açıktır | |
| 1.4 | Eftv ana ekranına ve Ayarlar'a bak | "Ana ekran koruması" ve "Ana Ekran tuşu" ayarı yoktur. "Senin için" altında Girişler satırı görünebilir (bkz. bölüm 4) | |

## 2. HOME tuşu ve TV açılışı

Bu ONVO'da (WhaleOS, TV arayüzü 10.4.13) TV, uygulamaların ana ekran kaydını kurulumda siliyor. Android'in varsayılan seçimi menüden de `set-home-activity` komutuyla da çalışmıyor: "Failed to set default home". HOME tuşunu erişilebilirlik servisiyle yakalamak aynı TV'de deneme uygulamasıyla çalıştı. İzin komutu [README](../README.md#varsayılan-ana-ekran)'de. Servis yalnızca bastığın HOME'a ve (ayar açıksa) TV'nin tam açılışına bakar; uykudan uyanınca kendini öne getirmez, izlenen canlı TV'yi kaplamaz.

| # | Yapılacak | Beklenen | Sonuç |
|---|---|---|---|
| H.1 | **HOME tuşu Eftv'yi açsın** ve **TV açılınca Eftv gelsin** satırlarını aç, izin komutunu çalıştır | İkisinde de "Açık" yazar | |
| H.2 | YouTube'dayken kumandadan HOME'a kısa bas | Eftv gelir | |
| H.3 | HOME'a 1 saniye basılı tut | TV'nin kendi ekranı gelir | |
| H.4 | Canlı TV / uydu yayınını aç, 1 dakika izle, kanal değiştir | Ses ve görüntü yerinde; Eftv öne çıkıp yayını kaplamaz | |
| H.5 | Canlı TV açıkken kumandadan kapat, biraz sonra aç | İzlediğin yayın gelir; Eftv onu kaplamaz | |
| H.6 | Fişi çek, 30 saniye sonra tak ve aç | Eftv birkaç saniye içinde gelir; izin durur | |
| H.7 | HDMI, kaynak, ses ve kanal tuşlarına bas | Eskisi gibi çalışır | |
| H.8 | HOME ayarını kapat, HOME'a bas | TV'nin kendi ekranı gelir | |

## 2b. Varsayılan ana ekran seçimi (izin veren TV'ler için)

| # | Yapılacak | Beklenen | Sonuç |
|---|---|---|---|
| 2.1 | **Eftv > Ayarlar > Varsayılan ana ekran** satırının altındaki yazıya bak | "Şu an: …" ile TV'nin kendi arayüzünün adı ya da "Henüz seçilmedi" yazar | |
| 2.2 | Satırı seç | Android'in kendi seçim penceresi ya da ayar ekranı açılır | |
| 2.3 | Vazgeç, geri dön | Varsayılan değişmemiştir | |
| 2.4 | Yeniden aç. Android'in penceresinde önce listeden **Eftv**'yi işaretle, sonra aşağıdaki **Varsayılan olarak ayarla** düğmesine bas (odak ilk başta İptal'dedir) | Satırda "Şu an: Eftv" yazar | |
| 2.5 | Aynı satırdan TV'nin arayüzünü geri seç, sonra yine Eftv'yi seç | İki yönde de çalışır | |

**2.2'de "Bu TV'nin ana ekran seçimi menüsü yok" yazarsa** ya da **2.4'ten sonra "Seçildi ama TV uygulamıyor" yazarsa** WhaleOS bu seçimi kısıtlıyor demektir. Eftv bunu zorlamaz. Hangisinin yazdığını not et; Ana Ekran tuşuna basınca Android "hangisi açılsın" diye soruyor mu, ona da bak.

### Menüden olmazsa: telefonla adb

Bu ONVO'da artık çalışmıyor; bkz. bölüm 2.

1. TV'de **USB hata ayıklama**yı aç; varsa **Ağ üzerinden hata ayıklama**yı da.
2. Telefondaki adb uygulamasıyla TV'nin IP adresine bağlan (port 5555) ve TV'de çıkan pencereyi onayla.
3. Shell bölümünde çalıştır:

   ```sh
   cmd package set-home-activity tv.dalga.launcher/.Home
   ```

   `Success` yazmalı.
4. Sonucu kontrol et:

   ```sh
   cmd package resolve-activity --brief -a android.intent.action.MAIN -c android.intent.category.HOME
   ```

   Son satır `tv.dalga.launcher/.Home` ise HOME tuşu Eftv'yi açar.
5. İşin bitince hata ayıklamayı kapat.

## 3. Kumanda

Her satırı önce **Eftv ana ekranındayken**, sonra **bir uygulamanın içindeyken**, sonra **bekleme ekranı (büyük saat) açıkken** dene.

| # | Tuş | Beklenen | Eftv'de | Uygulamada | Beklemede |
|---|---|---|---|---|---|
| 3.1 | HOME | Eftv ana ekranı, ilk uygulama odakta | | | |
| 3.2 | HDMI | TV'nin kendi HDMI ekranı | | | |
| 3.3 | TV | TV'nin kendi canlı yayın ekranı, uydu kanalları | | | |
| 3.4 | SOURCE | TV'nin giriş seçim penceresi | | | |
| 3.5 | Ses + / − / sessiz | Ses değişir | | | |
| 3.6 | BACK | Eftv'de bir adım geri, ana ekranda kalır; uygulamada uygulamanın geri davranışı | | | |
| 3.7 | Yön tuşları ve Tamam | Odak takılmadan ilerler | | — | İlk basış yalnızca saati kapatır |

HDMI ya da canlı TV izlerken HOME'a bas: Eftv gelmeli. Sonra TV ya da HDMI tuşuyla yayına geri dön.

## 4. Kapatıp açma

| # | Yapılacak | Beklenen | Sonuç |
|---|---|---|---|
| 4.1 | Kumandadan kapat, 10 saniye sonra aç | Son ekran ya da Eftv gelir, donma olmaz | |
| 4.2 | TV'nin fişini çek, 30 saniye sonra tak ve aç | Varsayılan Eftv ise Eftv gelir. Süresini yaz | |
| 4.3 | Geceden sabaha beklemede bırak, sabah aç | Saat ve tarih doğrudur, kumanda hemen yanıt verir | |
| 4.4 | Eftv'de 3 dakika hiçbir tuşa basma | Büyük saat gelir; bir tuş ana ekrana döndürür | |

WhaleOS'un açılışta kendi arayüzünü ya da son izlenen kanalı göstermesi TV'nin kararıdır. Öyleyse 4.2'ye yaz ve HOME tuşunun Eftv'yi açtığını kontrol et.

## 5. Uygulamalar

| # | Yapılacak | Beklenen | Sonuç |
|---|---|---|---|
| 5.1 | YouTube, Netflix, Disney+, Prime Video, beIN CONNECT ve Nuvio'yu tek tek aç | Hepsi açılır | |
| 5.2 | Her birinden HOME ile dön | Eftv gelir | |
| 5.3 | Her birinden BACK ile çık | Eftv'ye dönülür, odak açılan uygulamadadır | |
| 5.4 | Bir uygulamada Tamam'ı basılı tut; yerini değiştir, gizle, geri getir | Değişiklik kalıcıdır | |
| 5.5 | TV'yi kapatıp aç, favorilere bak | Sıra ve gizliler aynıdır | |
| 5.6 | Üstteki büyük içerik kartlarına bak | İçerik paylaşan uygulamalarda 1.4'teki gibi görünür | |

## 6. İnternet yokken

| # | Yapılacak | Beklenen | Sonuç |
|---|---|---|---|
| 6.1 | Modemi kapat ya da Wi-Fi'ı kes | Eftv açık kalır, nokta kırmızı olur | |
| 6.2 | İnternetsizken TV'yi kapatıp aç | Ana ekran ve uygulama simgeleri gelir | |
| 6.3 | İnterneti geri aç | Nokta kendiliğinden yeşil olur | |

## 7. Girişler satırı

"Senin için" satırının altındaki Canlı TV / HDMI / AV kısayolları. Satır yalnızca TV girişleri Android'e bildiriyorsa görünür; **kaplama ya da donma bırakmaması** ve **çalışmayan kutuların gizlenebilmesi** önemli.

| # | Yapılacak | Beklenen | Sonuç |
|---|---|---|---|
| 7.1 | Eftv'de aşağı in, "Senin için"in altındaki **Girişler** satırını bul | Canlı TV ve varsa HDMI 1-3, AV kutuları görünür | |
| 7.2 | **Canlı TV**'yi seç | TV'nin canlı yayın / uydu ekranı açılır | |
| 7.3 | Canlı TV'den HOME ile Eftv'ye dön | Eftv gelir, yayın kapanır, donma olmaz | |
| 7.4 | **HDMI 1** (bir cihaz takılıysa) seç | TV o HDMI girişine geçer | |
| 7.5 | Çalışmayan ya da açılmayan bir kutuya bas | Bir şey olmazsa not et: hangi kutu, ne oldu | |
| 7.6 | Açılmayan kutuyu **basılı tut > Gizle** | Kutu satırdan kalkar | |
| 7.7 | **Ayarlar > Gizli girişler** | Gizlenen giriş listede; seçince geri gelir | |
| 7.8 | **Ayarlar > Girişler satırı**'nı kapat | Satır tümüyle kaybolur; tekrar açınca gelir | |

7.5'te hangi kutuların açıldığını / açılmadığını yazman önemli: açılmayanları ya düzeltiriz ya da gizleriz.

## Geri dönüş

- Varsayılanı değiştirmek: **Eftv > Ayarlar > Varsayılan ana ekran** ya da TV'nin **Ayarlar > Uygulamalar** bölümü.
- Tamamen kaldırmak: TV'nin **Ayarlar > Uygulamalar > Eftv > Kaldır**. TV kendi arayüzüne döner.
