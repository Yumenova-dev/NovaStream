dependencies {
    compileOnly("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
}

version = 3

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
