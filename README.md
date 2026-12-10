# MultiTempo 1.0.0-rc.1

Android 9 ve üzeri için çevrimdışı müzik oynatıcı. Bu paket yayın adayı kaynak kodudur. Android derlemesi ve cihaz kabulü bekliyor.

## Derleme ve kurulum

Flutter SDK (Dart 3.13 veya üzeri, 4.0 öncesi), Android SDK, Android Studio JDK ve Git gerekir. İlk derlemede Flutter paket depolarına, Google Maven ve Gradle dağıtımlarına erişim gerekir. Komutları pubspec.yaml bulunan klasörde çalıştırın.

~~~powershell
flutter pub get
flutter build apk --debug
adb devices
adb -s emulator-5554 install -r build/app/outputs/flutter-apk/app-debug.apk
~~~

Cihaz kimliğini adb devices çıktısından seçin. Güncelleme için önceki kurulumla aynı imza gerekir. İmza uyuşmazlığında mevcut kurulumu kaldırmak yerel verileri siler.

## Uygulama

Kütüphaneyi açıp dosya veya klasör seçin. Şarkı menüsünden favorileri ve listeleri yönetin. Oynatıcıdaki Kuyruk düğmesi parça sırasını düzenler. EQ düğmesi ses profillerini ve spektrumu açar.

## Cihaz kabulü

Her senaryo için aynı cihazda, aynı çıkışla önce ve sonra ölçüm alın. PowerShell örnekleri açık uygulamadan yalnızca ölçüm toplar.

~~~powershell
.\Measure-Device.ps1 -Scenario kilit30 -Route Bluetooth -Phase before
.\Measure-Device.ps1 -Scenario kilit30 -Route Bluetooth -Phase after
~~~

İki ölçüm arasında 30 dakika ekran kilidi senaryosunu uygulayın. Birden fazla cihaz bağlıysa -Serial ile hedef seçin. measurements klasöründeki JSON, uygulamanın PSS belleğini KiB olarak ve cihaz genelindeki pil durumunu kaydeder. Uygulama bazında enerji tüketimi için ayrı profil gerekir.

Ayrıca 10 bin parçalık katalog, büyük dosya, kayıp dosya, iptal edilmiş erişim, kulaklık ayrılması, çağrı, Bluetooth, kuyruk kurtarma, EQ ve temiz kurulum ile imzalı yükseltme davranışlarını kaydedin. Her kusur için cihaz, sürüm, beklenen ve gözlenen davranış ile düzeltme sonrası sonucu yazın.

## Yayın imzası

Yetkili yayın anahtarının bilgilerini yerelde android/key.properties içine storeFile, storePassword, keyAlias ve keyPassword alanlarıyla ekleyin. storeFile için tam yol ve Windows üzerinde ileri eğik çizgi kullanın. Anahtar ve parola dosyalarını dağıtım paketinden uzak tutun.

~~~powershell
flutter build apk --release
apksigner verify --verbose --print-certs build/app/outputs/flutter-apk/app-release.apk
Get-FileHash build/app/outputs/flutter-apk/app-release.apk -Algorithm SHA256
~~~

Sertifika parmak izini beklenen yayın sertifikasıyla karşılaştırın. Kararlı sürüm için cihaz kabulünden sonra sürüm etiketini ve yapı numarasını güncelleyin.
