# Add project specific ProGuard rules here.
# You can control the set of applied configuration files using the
# proguardFiles setting in build.gradle.
#
# For more details, see
#   http://developer.android.com/guide/developing/tools/proguard.html

# If your project uses WebView with JS, uncomment the following
# and specify the fully qualified class name to the JavaScript interface
# class:
#-keepclassmembers class fqcn.of.javascript.interface.for.webview {
#   public *;
#}

# Uncomment this to preserve the line number information for
# debugging stack traces.
#-keepattributes SourceFile,LineNumberTable

# If you keep the line number information, uncomment this to
# hide the original source file name.
#-renamesourcefileattribute SourceFile

# Navigation resolves singleton route serializers by reflection, even when the
# route is only referenced by its KClass (for example, a restored onboarding route).
-keepclasseswithmembers @kotlinx.serialization.Serializable class com.breckneck.debtbook.core.navigation.* {
    public static ** INSTANCE;
    kotlinx.serialization.KSerializer serializer();
}

# BackupCodec writes these records with Gson and reads the existing JSON keys explicitly.
-keepclassmembers,allowoptimization class com.breckneck.deptbook.domain.model.AppDataLists,com.breckneck.deptbook.domain.model.HumanDomain,com.breckneck.deptbook.domain.model.DebtDomain,com.breckneck.deptbook.domain.model.Finance,com.breckneck.deptbook.domain.model.FinanceCategory,com.breckneck.deptbook.domain.model.Goal,com.breckneck.deptbook.domain.model.GoalDeposit,com.breckneck.deptbook.domain.model.JournalEntry,com.breckneck.deptbook.domain.model.ExpenseLimit {
    !static !transient <fields>;
}
-keepclassmembers,allowoptimization class com.breckneck.deptbook.domain.bank.BankAccount,com.breckneck.deptbook.domain.bank.BankBatch,com.breckneck.deptbook.domain.bank.BankEntry {
    !static !transient <fields>;
}
-keepclassmembers,allowoptimization enum com.breckneck.deptbook.domain.model.CardMode,com.breckneck.deptbook.domain.util.FinanceCategoryState {
    public static final ** *;
}

# The Google Drive client reads @Key fields and creates response models reflectively.
-keepclassmembers,allowoptimization class com.google.api.** extends com.google.api.client.util.GenericData {
    @com.google.api.client.util.Key <fields>;
    public <init>();
}

# The HSSF exporter uses BIFF records without the AWT palette or HPSF diagnostic renderer.
-dontwarn java.awt.Color
-dontwarn javax.xml.bind.DatatypeConverter

# Release omits libandroidx.graphics.path.so. Prevent inlining from hiding a new
# dependency on its loader or JNI methods, then fail if any path code is used.
-keep,allowshrinking class androidx.graphics.path.** { *; }
-checkdiscard class androidx.graphics.path.** { *; }
