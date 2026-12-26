# Eftv 1.5 test raporu

**Gerçek ONVO TV'de henüz hiçbir şey denenmedi.** Aşağıdakiler otomatik testler ve emülatör sonuçlarıdır. TV'de yapılacaklar: [ONVO test planı](onvo-test-plani.md).

## Otomatik testler (Android 13 kurallarıyla, 56 test, 0 hata)

| İstenen | Test | Sonuç |
|---|---|---|
| MAIN/HOME olarak tanınma | `MAIN HOME DEFAULT adayidir` | Geçti |
| LEANBACK_LAUNCHER olarak listelenme | `LEANBACK_LAUNCHER olarak listelenir` | Geçti |
| Varsayılan ana ekran kontrolü ve varsayılan değilken doğru durum | `varsayilan ana ekran dogru okunur`, `ayarlar varsayilani gosterir ve secimi Android'in ekranina birakir` | Geçti |
| Ana Ekran tuşuyla geri gelme | `ana ekran tusu acik olan Eftv'yi basa dondurur` | Geçti |
| Yön tuşları | `HomeViewTest` içindeki gezinme testleri | Geçti |
| Uygulama açma ve dönme | `uygulama acilir, geri donunce ekran ve odak yerindedir` | Geçti |
| HDMI/TV girişi yöneten kod kalmaması | `giris ve canli tv koduna, servise ya da fazla izne yer yok` | Geçti |
| TV, HDMI, kaynak tuşlarının yakalanmaması | `TV, HDMI, kaynak ve uretici tuslari hicbir durumda yakalanmaz` | Geçti |
| Çökmenin ana ekran tercihini değiştirmemesi | `ikinci cokmede onbellek silinir, ucuncude…` | Geçti |
| Favori ve tercihlerin kalıcılığı | `yeniden acilinca favoriler, sira ve tercihler durur` | Geçti |
| TV seçimi uygulamıyorsa bunun söylenmesi | `TV secimi uygulamiyorsa satir bunu soyler` | Geçti |
| 1.4'ten geçiş | `eski surumde kapatilan ana ekran adayligi geri gelir, tercihler korunur` | Geçti |
| Bellekte tek kopya | `simgeden ve Ana Ekran tusundan acilinca bellekte tek kopya kalir` | Geçti |

## Emülatör: Android TV 9, 1 GB RAM

| Deneme | Sonuç |
|---|---|
| 1.4'ün üstüne kurulum, koruma açık ve ana ekran adaylığı kapalıyken | Adaylık geri geldi; favoriler ve izinler korundu; varsayılan değişmedi; Android eski erişilebilirlik kaydını kendisi kaldırdı |
| Eftv varsayılanken Ana Ekran tuşu, ayarlardan ve başka uygulamadan | Eftv geldi |
| Uygulama açma, Geri ile dönme | Çalıştı |
| Yeniden başlatma, internet kapalıyken | Eftv kendiliğinden geldi, nokta kırmızı |
| Bir dakikada üç çökme | Eftv içerik kartları olmadan açıldı, ana ekran adayı olarak kaldı |
| İçerik kartları, kaldırılan izinler olmadan | Göründü |
| Boşta 20 saniye | 0 kare çizildi |
| Bellek | Yaklaşık 23 MB; ekran kartı belleği hariç |

## Emülatör: Android TV 13 (ONVO ile aynı Android sürümü, WhaleOS değil)

| Deneme | Sonuç |
|---|---|
| Kurulum, ana ekran adaylığı | Kuruldu, aday olarak listelendi |
| **Varsayılan ana ekran** satırı | Android'in "Eftv varsayılan ana ekran uygulamanız olsun mu?" penceresi açıldı |
| Pencerede İptal | Varsayılan değişmedi |
| Pencerede Eftv'yi seçme | Android seçimi kaydetti. Ana Ekran tuşu yine Google'ın arayüzünü açtı, çünkü o arayüz öncelikli kayıtlı. Eftv satırda "Seçildi ama TV uygulamıyor" yazdı |
| Google arayüzü emülatörde kapatılınca | Ana Ekran tuşu Eftv'yi açtı |
| Uygulama açma, Geri ve Ana Ekran ile dönme | Çalıştı |
| Üç çökme | Seçim Eftv'de kaldı, Eftv her seferinde yeniden açıldı |
| Yeniden başlatma | Google arayüzü kapalıyken Eftv kendiliğinden geldi |
| Boşta 20 saniye | 1 kare (saat değişimi) |
| Bellek | Yaklaşık 21 MB; ekran kartı belleği hariç |

Emülatörde içerik paylaşan uygulama olmadığı için içerik kartları Android 13'te görülemedi; okuma hatasız çalıştı. Kartlar Android 9 emülatöründe göründü.

## Bilinen sınırlar

- **TV'nin arayüzü öncelikliyse seçim uygulanmayabilir.** Google'ın Android TV arayüzü kendini yüksek öncelikle kaydeder. Android 9 ve 13 emülatörlerinde sistem Eftv seçimini kabul etti ama Ana Ekran tuşu yine Google'ın arayüzünü açtı. WhaleOS'un nasıl davrandığını yalnızca ONVO'da görebiliriz. Eftv bu durumda satırda "Seçildi ama TV uygulamıyor" yazar, seçimi zorlamaz.
- **Android'in kendi çökme önlemi:** Varsayılan ana ekran üçüncü taraf bir uygulamaysa ve çökerse Android onun varsayılan kaydını kendisi silebilir (Android 9'da görüldü; Android 13'te seçim korundu). Bu Eftv'nin kodu değildir ve kapatılamaz.
- Emülatörde HDMI girişi, uydu alıcısı ve ONVO kumandası yoktur; bu tuşlar yalnızca otomatik testle denetlendi.

## Kaldırılan izinler

| İzin | Neden kaldırıldı |
|---|---|
| `QUERY_ALL_PACKAGES` | Yalnızca simgesi gizli canlı yayın uygulamasını bulmak içindi. Google Play de bu izni kısıtlar. Uygulamaları görmek için dar kapsamlı `<queries>` tanımları yeterli |
| `com.android.providers.tv.permission.READ_EPG_DATA` | Yayın akışı artık okunmuyor. Android 13'ün sistem dosyalarında da içerik listesini okumak bu izni istemiyor |
| Erişilebilirlik servisi (`BIND_ACCESSIBILITY_SERVICE`) | Ana ekran koruması kaldırıldı |

`READ_TV_LISTINGS` **duruyor**: üstteki içerik kartları ve "Senin için" satırı uygulamaların önerilerini bu izinle okur. Kanal ya da giriş okumak için kullanılmaz. İzin verilmezse Eftv bu iki bölüm olmadan çalışır.
