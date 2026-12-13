# CodeFlash

[![CI](https://img.shields.io/github/actions/workflow/status/Flash-Team-1/CodeFlash/ci.yml?branch=main&label=CI)](https://github.com/Flash-Team-1/CodeFlash/actions)
[![Release](https://img.shields.io/github/v/release/Flash-Team-1/CodeFlash?display_name=tag&sort=semver)](https://github.com/Flash-Team-1/CodeFlash/releases)
[![License](https://img.shields.io/github/license/Flash-Team-1/CodeFlash)](LICENSE)

**CodeFlash** بيئة تطوير أندرويد متكاملة بتشتغل على الأندرويد نفسه، من تطوير فريق **FLASH Team**.
تقدر تكتب Kotlin وJava، وتعاين واجهات Compose وXML، وتبني وتوقّع وتثبّت APK من الموبايل مباشرة،
من غير كمبيوتر ولا سيرفر بناء خارجي. وفي نسخة سطح مكتب لويندوز ولينكس مبنية من نفس الكود.

<p align="center">
  <img src="docs/assets/screen-01-hero.png" width="240" alt="المحرر" />
  <img src="docs/assets/screen-02-compose-preview.png" width="240" alt="معاينة Compose" />
  <img src="docs/assets/screen-04-build-apk.png" width="240" alt="بناء APK" />
</p>

## المميزات

- تحرير Kotlin وJava: إكمال تلقائي، استيراد تلقائي، أخطاء أثناء الكتابة مع إصلاحات سريعة،
  انتقال للتعريف والتنفيذ، إعادة تنسيق وتنظيم الاستيرادات.
- إكمال وتحقق لملفات XML الخاصة بأندرويد: الواجهات والمانيفست وملفات الموارد.
- دوال Compose `@Preview` بتتعرض جنب الكود وبتتحدث أثناء التحرير، ومعاينة لواجهات XML
  بما فيها الـ custom views بتاعتك.
- البناء بيتم على الجهاز نفسه: aapt2 وkotlinc وecj وD8/R8 وapksigner، وبناء تزايدي سريع.
  الناتج ممكن يكون APK تجريبي، أو APK/AAB إصدار موقّع بمفتاحك الخاص.
- مشاريع متعددة الوحدات، build variants، وViewBinding، وAIDL، وKSP (Room وHilt)،
  وملف `google-services.json` الخاص بـ Firebase.
- الاعتماديات من Maven Central ومستودع جوجل وملفات JAR وAAR المحلية.
- استيراد مشروع Gradle موجود، أو تصدير مشروعك كمشروع Gradle يفتح في Android Studio.
- Git: استنساخ وكوميت وفروع ودمج وstash ودفع، ومع تسجيل دخول GitHub تقدر تستنسخ
  مستودعات خاصة وتفتح pull requests.
- وكيل ذكاء اصطناعي اختياري للبرمجة بيستخدم مفتاح API بتاعك
  (Anthropic أو Gemini أو OpenAI أو OpenRouter).
- الإضافات تقدر تضيف لغات وخطوات بناء ونوافذ أدوات وقوالب مشاريع،
  ودعم C/C++ (NDK) إضافة منفصلة.

## القيود الحالية

- CodeFlash لا يشغّل Gradle. سكربتات البناء بتتقرأ عند استيراد المشروع (الاعتماديات،
  كتالوجات الإصدارات، خيارات `android {}` الشائعة)، لكن إضافات Gradle ومنطق البناء المخصص لا يُنفَّذ.
- إضافات مترجم Kotlin المتاحة هي المدمجة فقط: Compose وkotlinx.serialization وParcelize.
- دعم Kotlin أحدث من دعم Java وفيه حواف خشنة أكتر.
- المشاريع الكبيرة بطيئة في الفهرسة والبناء على الموبايلات قليلة الرام.

لو في حاجة محتاجها ومش موجودة، افتح issue. بيفرق معانا نعرف الناس بتحاول تبني إيه.

## التحميل

- [إصدارات GitHub](https://github.com/Flash-Team-1/CodeFlash/releases): ملف APK للأندرويد،
  ونسخ سطح المكتب لويندوز ولينكس.

## إزاي بيشتغل

Gradle تقيل على الموبايل، فـ CodeFlash عنده نموذج مشروع خاص بيه. بناء كل وحدة عبارة عن
رسم مهام بفحوصات تحديث، زي Gradle، والمهام بتنادي أدوات أندرويد مباشرة بدل ما تعدي على
Android Gradle Plugin. تعديل ملف واحد بيعيد تشغيل المهام المعتمدة عليه بس.

تحليل Java بيستخدم Eclipse JDT، وKotlin بيستخدم محلل مترجم Kotlin مع تحليل CodeFlash الخاص
فوقه، فالإكمال مش محتاج يبدأ جلسة مترجم كاملة مع كل ضغطة زر. فهارس الرموز للمكتبات وAndroid SDK
بتتخزن على القرص وبتتقرأ في مكانها، فاستهلاك الذاكرة ثابت مهما كبر المشروع.

معاينات Compose مش بتثبّت حاجة: كود المشروع المترجم بيشتغل في مفسر بايت كود جوه البيئة نفسها،
على Compose runtime الحقيقي.

تفاصيل أكتر في [docs/architecture.md](docs/architecture.md)، وقائمة المستندات الكاملة في
[docs/README.md](docs/README.md).

## البناء من المصدر

محتاج JDK 17 أو أحدث (CI بيستخدم JDK 25)، وAndroid SDK مطلوب للبناء الكامل بس.

```sh
# الوحدات الأساسية فقط: JVM عادي، من غير Android SDK
CI_CORE_ONLY=true ./gradlew check

# كل حاجة، بما فيها واجهة Compose وتطبيق الأندرويد
./gradlew build

# تشغيل نسخة سطح المكتب
./gradlew :ide-desktop:run

# بناء تطبيق الأندرويد
./gradlew :ide-android:assembleDebug
```

## هيكل المشروع

```
platform/      خدمات أساسية من غير معرفة خاصة بالبيئة؛ كل حاجة معتمدة عليها
lang/          واجهة اللغات والفهارس والتحليل وباك إند Java/Kotlin/XML
build-system/  محرك المهام التزايدي وخطوط بناء JVM
run/           تشغيل كود المشروع على الجهاز: مفسر وآلة بايت كود وAWT/Swing
android/       دعم أندرويد: facets وvariants وبيانات SDK ومعاينة الواجهات
services/      الاعتماديات والتحكم في الإصدارات ومخزن المشاريع والتحليلات ووكيل الذكاء الاصطناعي
plugins/       واجهة الإضافات والمضيف اللي بيحمّلها
app/           واجهة Compose ومشغّلات الأندرويد وسطح المكتب وسطر الأوامر
tools/         أدوات الاختبار
```

مسارات مشاريع Gradle مسطحة (`:lang-kotlin` موجود في `lang/lang-kotlin`)،
وملف `settings.gradle.kts` بيربطها. [docs/modules.md](docs/modules.md) بيوصف كل وحدة.

## الاختبارات والأداء

جودة الإكمال وزمن المحرر والفهرسة وأداء البناء بيتقاسوا مقابل خطوط أساس محفوظة بمهام
`regressionTest`، والأرقام دي بتتجدد مع كل إصدار.

<!-- AUTOGEN:benchmarks:START -->
| Area | Metric | Result |
|---|---|---|
| Java completion **quality** | recall / top-1 / MRR | **100%** / 75% / 0.88 |
| Java completion **latency** (per keystroke) | member access / type ref | **4.3 ms** / 2.8 ms |
| Symbol **index** quality | recall / top-1 / MRR | **100%** / 90% / 0.95 |
| Symbol **index** query | prefix / fuzzy | ~4.4 µs / ~56 ns |
<!-- AUTOGEN:benchmarks:END -->

الـ recall يعني العنصر المتوقع ظهر في قائمة الإكمال ولا لأ، وtop-1 يعني ظهر أول واحد،
وMRR متوسط مقلوب الترتيب. الزمن متقاس على جهاز المطوّر، فاعتبره رقمًا تقريبيًا.

<!-- AUTOGEN:tests:START -->
**2659** tests passing across **446** suites · 0 failing · 8 skipped (framework / `CI_CORE_ONLY`).
<!-- AUTOGEN:tests:END -->

## المساهمة

تقارير الأخطاء وطلبات الدمج مرحب بيها. لأي حاجة أكبر من إصلاح صغير، افتح issue الأول
عشان نتفق على الأسلوب. قبل ما تبعت pull request شغّل `CI_CORE_ONLY=true ./gradlew check`،
وهو نفس اللي CI بيشغّله.

مطوّرو الإضافات يبدأوا من [docs/writing-plugins.md](docs/writing-plugins.md).

## الحقوق والترخيص

**© 2026 FLASH Team. All Rights Reserved**

CodeFlash مشروع فريق **FLASH Team** — إبراهيم (ꜱɪʀ ʙᴀʀʜᴏᴏᴏᴍ) وصحابه في منظمة
[Flash-Team-1](https://github.com/Flash-Team-1) على GitHub:

- GitHub: [Hema8756](https://github.com/Hema8756)
- إنستجرام: [x9_sung_7x](https://www.instagram.com/x9_sung_7x/)
- فيسبوك: [Hema EL Knany](https://facebook.com/hema.el.knany)
- واتساب: [راسلنا](https://wa.me/+201067668406/?text=السلام+عليكم)

المشروع مبني على **CodeAssist** من المطوّر الأصلي
[tyron12233](https://github.com/tyron12233/CodeAssist)، وحقوقه الأصلية محفوظة.

الكود مرخّص تحت رخصة GNU General Public License v3.0 أو أحدث. شوف [LICENSE](LICENSE).

وحدات واجهة الإضافات (`plugin-api` و`plugin-ui-api` و`platform-core` و`vfs-api`
و`project-model-api` و`language-api` و`index-api` و`analysis-api` و`build-api`) شايلة كمان
استثناء Classpath (شوف [LICENSE-EXCEPTION](LICENSE-EXCEPTION))، فأي إضافة مترجمة ضدها
تقدر تستخدم أي رخصة.

الرخصة بتغطي الكود مش الاسم، وعشان كده النسخة المعدّلة دي شايلة اسمها الخاص CodeFlash
بهوية فريق FLASH Team. شوف [TRADEMARKS.md](TRADEMARKS.md).
