-dontnote **
-dontwarn **

# classes that yield highest reduction in size
-keep class !androidx.**, !com.mohamedrejeb.**, !org.apache.** { *; }
# fork: found by its name in META-INF/services only; without this line it is taken for unused and left out
-keep class org.apache.pdfbox.jbig2.** { *; }
