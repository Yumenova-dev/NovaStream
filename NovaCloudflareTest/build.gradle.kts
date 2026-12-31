dependencies {
    compileOnly("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.1")
}

version = 1

cloudstream {
    description = "NovaStream Cloudflare verification test provider"
    authors = listOf("Yumenova-dev")
    status = 1
    tvTypes = listOf("Movie")
    language = "en"
    iconUrl = "https://www.google.com/s2/favicons?domain=cloudflare.com&sz=128"
}

android {
    buildFeatures {
        buildConfig = true
    }
}
