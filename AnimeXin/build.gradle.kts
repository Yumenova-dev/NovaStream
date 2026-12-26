dependencies {
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
}

version = 1

cloudstream {
    description = "AnimeXin anime streaming provider"
    authors = listOf("Yumenova-dev")
    status = 1
    tvTypes = listOf("Anime")
    language = "en"
    iconUrl = "https://www.google.com/s2/favicons?domain=animexin.dev&sz=128"
}

android {
    buildFeatures {
        buildConfig = true
        viewBinding = true
    }
}
