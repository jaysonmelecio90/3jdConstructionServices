# Room entities and DAOs are kept by Room's own consumer rules.
# OkHttp ships its own rules. Nothing app-specific needs keeping: no reflection-based serialization is used.
-dontwarn org.conscrypt.**
-dontwarn org.bouncycastle.**
-dontwarn org.openjsse.**
