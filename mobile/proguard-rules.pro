# Siyah Sancak — R8 kuralları (yalnızca sürüm derlemesi).
#
# AGP varsayılanı (proguard-android-optimize.txt) ile her bağımlılığın kendi
# tüketici kuralları birleşir: media3, Room, WorkManager ve kotlinx-serialization
# paketleriyle birlikte kural taşır. Bu dosya yalnızca adı yansıma ile aranan ya
# da alan adı sözleşme olan sınıfları tutar; fazlası gereksiz yere şişer.

# WorkManager görevi sınıf adıyla üretilir (Configuration.Provider + isimli
# iş). Ad küçültülürse planlanan kaynak eşzamanlaması bulunamaz hâle gelir.
-keepnames class * extends androidx.work.ListenableWorker
-keepclassmembers public class * extends androidx.work.ListenableWorker {
    public <init>(...);
}

# @Serializable sınıfların alanları panelin JSON sözleşmesidir; eşleyici
# sınıfları ($$serializer) ve Companion üyeleri yerinde kalsın.
-keepclassmembers @kotlinx.serialization.Serializable class ** { *; }
-keepclassmembers class **$$serializer { *; }

# Yığın izleri okunabilir kalsın: çökme raporu kullanılmıyor ama sürüm günlükleri
# bu izlerle okunuyor. Satır numaraları yeniden eşlenmiş hâlde yazılır.
-renamesourcefileattribute SourceFile
-keepattributes SourceFile,LineNumberTable
