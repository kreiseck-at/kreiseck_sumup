# Nur mit Tap to Pay (kreiseckSumupTapToPay=true) an die App weitergegeben.
#
# Das SDK bringt WorkManager mit Room 2.6.1. Dessen Regel behält im vollen R8-Modus nur den
# Namen der erzeugten Datenbank (WorkDatabase_Impl), nicht ihren leeren Konstruktor, den Room
# per Reflexion aufruft. Ohne ihn stürzt die App schon beim Start ab.
-keep class * extends androidx.room.RoomDatabase {
    <init>();
}
