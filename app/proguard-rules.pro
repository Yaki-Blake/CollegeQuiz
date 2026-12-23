# 题库用 org.json 手工解析，无反射、无序列化框架。
# 但 Fragment / ViewModel 会被 FragmentManager、ViewModelProvider 反射重建，必须保留类名与构造器。
-keep public class * extends androidx.fragment.app.Fragment { <init>(); }
-keep class * extends androidx.lifecycle.AndroidViewModel { <init>(android.app.Application); }
-keep class * extends androidx.lifecycle.ViewModel { <init>(); }
-keep class com.shuanitou.quiz.databinding.** { *; }
-dontwarn org.jetbrains.annotations.**