# چک‌نشان

چک‌نشان دفتر چک آفلاین اندروید برای مغازه‌دارها و حسابدارهای کسب‌وکار کوچک است. رابط برنامه فارسی و راست‌به‌چپ است، تاریخ‌ها به تقویم شمسی نمایش داده می‌شوند و مبلغ‌ها به تومان وارد می‌شوند.

- ثبت و ویرایش چک‌های دریافتی و پرداختی، فیلتر دفتر، پیگیری و بایگانی
- مدیریت دسته‌چک و اتصال چک پرداختی به برگ، با آزادشدن برگ پس از حذف چک
- یادآوری سررسید، پیش‌یادآوری و پیگیری چک برگشتی
- رأس‌گیری جداگانه برای چک‌های دریافتی و پرداختی با ورودی دستی یا از دفتر
- قفل برنامه با رمز یا اثر انگشت، در دستگاه سازگار، و پشتیبان‌گیری دستی رمزدار

شناسهٔ نسخهٔ انتشار `ir.checkneshan.app` است. حداقل نسخهٔ گوشی Android 8.0 است. پروژه با Kotlin، Jetpack Compose و Room ساخته شده است.

## شروع کار

مخزن را در Android Studio باز کنید و Android SDK 36 را نصب کنید. برای ساخت از Gradle Wrapper و JDK سازگار با Android Gradle Plugin 9.3.3 استفاده کنید.

```powershell
git clone https://github.com/waxew/ChekNeshan.git
cd ChekNeshan
.\gradlew.bat :app:assembleDebug :app:lintDebug
```

در macOS و Linux از `./gradlew` استفاده کنید. خروجی debug در `app/build/outputs/apk/debug/` قرار می‌گیرد.

- [راهنمای ساخت، نصب و امضای انتشار](docs/BUILD_AND_RELEASE.md)
- [راهنمای استفاده و بررسی یادآوری بعد از راه‌اندازی مجدد](docs/USER_GUIDE.md)
- [طرح جامع محصول](docs/PROJECT_BLUEPRINT.md) و [نقشهٔ راه و معیارهای پذیرش](docs/DEVELOPMENT_ROADMAP.md)
- [معماری](docs/ARCHITECTURE.md)، [طرح داده](docs/DATABASE_SCHEMA.md) و [قراردادها](docs/API_CONTRACTS.md)
- [طراحی رابط](docs/UI_DESIGN_SYSTEM.md)، [وابستگی قابلیت‌ها](docs/FEATURE_DEPENDENCIES.md) و [تصمیم‌ها](docs/DECISIONS.md)
- [وضعیت قابلیت‌ها](docs/FEATURE_STATUS.md)، [تاریخچهٔ کار](docs/CHANGELOG_AI.md) و [ادامهٔ کار](docs/HANDOFF.md)

## وضعیت انتشار

سورس این مخزن شامل قابلیت‌های نسخهٔ ۱٫۰ است. پذیرش نسخهٔ نهایی با ثبت نتیجهٔ آزمون روی دستگاه و تأیید امضای APK تکمیل می‌شود. آزمون ثبت‌شدهٔ قبلی روی Redmi مربوط به نمونهٔ اولیهٔ یادآور است.
