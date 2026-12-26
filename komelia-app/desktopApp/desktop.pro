-dontnote **
-dontwarn **

# classes that yield highest reduction in size
-keep class !androidx.**, !com.mohamedrejeb.**, !org.apache.** { *; }
# fork (24 Dec): PDFs. PDFBox finds its logging, its handlers of passwords and the reader of black-and-white scans by
# their names only: they were taken for unused, and no PDF on the computer could be opened in a release build
-keep class org.apache.pdfbox.** { *; }
-keep class org.apache.fontbox.** { *; }
-keep class org.apache.commons.logging.** { *; }
# fork (26 Dec): CB7 books. The ways of packing are found through the enum's list of them, which was taken for unused
-keepclassmembers enum org.apache.commons.compress.** { public static **[] values(); }
