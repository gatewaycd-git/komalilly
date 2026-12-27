# Modified in this fork of Komelia (https://github.com/Snd-R/Komelia); see README.md, "About this fork".
-dontwarn java.sql.JDBCType
-dontwarn org.jboss.vfs.**
-dontwarn org.osgi.framework.**
-dontwarn org.postgresql.util.PGobject
-dontwarn software.amazon.awssdk.**
-dontwarn com.github.luben.zstd.**
-dontwarn com.codahale.metrics.**
-dontwarn java.lang.management.**
-dontwarn javax.management.**

-keep class org.flywaydb.core.internal.logging.slf4j.** { *; }
-keep class org.sqlite.** { *; }
-keep class ch.qos.logback.classic.android.** { *; }
-keep class ch.qos.logback.classic.pattern.** { *; }
# fork: made from assets/logback.xml by their names; without them there is no log
-keep class ch.qos.logback.classic.encoder.** { *; }
-keep class ch.qos.logback.core.pattern.** { *; }
-keep class ch.qos.logback.core.encoder.** { *; }
-keep class io.github.snd_r.komelia.** { *; }
-keep class snd.komelia.** { *; }

# fork (27 Dec): the app died in Android's own compiled code of OkHttp's toCanonicalHost (Moto, Android 16, OkHttp 5.5.0,
# while loading a cover), as in other apps: R8 folds this large table into that method. Kept apart, the method stays small.
# https://github.com/organicmaps/organicmaps/issues/14702
-keep,allowobfuscation class okhttp3.internal.idn.** { <fields>; <methods>; }
