# Nur mit Tap to Pay (kreiseckSumupTapToPay=true) an die App weitergegeben.
#
# Das SDK bringt WorkManager mit Room 2.6.1. Dessen Regel behält im vollen R8-Modus nur den
# Namen der erzeugten Datenbank (WorkDatabase_Impl), nicht ihren leeren Konstruktor, den Room
# per Reflexion aufruft. Ohne ihn stürzt die App schon beim Start ab.
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}

# Nativer Code des SDK (Zahlungskern, Schutz gegen Manipulation, sichere PIN-Eingabe) erreicht
# Klassen und Konstruktoren per Reflexion, das sieht R8 nicht. Seit SDK 1.1.7 schalten dessen
# Regeln das Schrumpfen nicht mehr ab; im vollen R8-Modus fehlten dann Teile, und der Dienst im
# Prozess :tap_to_pay_process stürzte beim Start ab. Das SDK bleibt darum ganz.
-keep class com.sumup.taptopay.** { *; }
-keep class com.zimperium.** { *; }
-keep class com.whitecryption.** { *; }
-keep class ca.amadis.** { *; }
