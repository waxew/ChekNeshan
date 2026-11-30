# ساخت و انتشار چک‌نشان

## پیش‌نیازها و ساخت

در Android Studio پروژهٔ ریشه را باز کنید و Android SDK Platform 36 و Build Tools 36 را نصب کنید. پروژه از Gradle Wrapper 9.5.0 و Android Gradle Plugin 9.3.3 استفاده می‌کند. مسیر SDK در `ANDROID_HOME` یا `local.properties` محلی تعیین می‌شود. برای دانلود وابستگی‌های نخستین ساخت به دسترسی Google Maven و Maven Central نیاز است.

| فرمان در ویندوز | خروجی |
| --- | --- |
| `.\gradlew.bat :app:assembleDebug` | APK توسعه در `app/build/outputs/apk/debug/` |
| `.\gradlew.bat :app:lintRelease` | گزارش lint در `app/build/reports/` |
| `.\gradlew.bat :app:connectedDebugAndroidTest` | اجرای آزمون‌های دستگاه متصل و گزارش در `app/build/reports/androidTests/` |
| `.\gradlew.bat :app:assembleRelease` | APK انتشار بدون امضا در `app/build/outputs/apk/release/` |

## امضای نسخهٔ انتشار

در Android Studio مسیر **Build → Generate Signed Bundle / APK** را باز کنید، **APK** و سپس ماژول **app** و نوع **release** را انتخاب کنید. برای به‌روزرسانی نسخه‌های منتشرشده با امضای فعلی، از کلید موجود با نام مستعار `checkneshan-release` استفاده کنید. مسیر فایل کلید و رمزها را در محیط محلی وارد کنید.

روی خروجی امضاشده این فرمان را اجرا و اثرانگشت گواهی را با گواهی انتشار مقایسه کنید.

```text
apksigner verify --verbose --print-certs CheckNeshan-1.0.0.apk
```

APK توسعه با شناسهٔ `ir.checkneshan.app.debug` و APK انتشار با شناسهٔ `ir.checkneshan.app` نصب می‌شود.

## نصب آزمایشی

برای نصب APK امضاشده روی گوشی متصل، USB debugging را روی دستگاه فعال کنید و مجوز اتصال رایانه را تأیید کنید.

```text
adb devices -l
adb -s DEVICE_SERIAL install -r CheckNeshan-1.0.0.apk
```

برای ثبت نتیجه، نسخهٔ برنامه، مدل دستگاه، نسخهٔ اندروید، وضعیت مجوزها، زمان مورد انتظار و زمان ثبت‌شدهٔ اعلان را در گزارش آزمون بنویسید. [سناریوهای پذیرش](DEVELOPMENT_ROADMAP.md)
