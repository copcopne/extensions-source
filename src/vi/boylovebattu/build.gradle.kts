import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "Boy Love Bat Tu"
    versionCode = 0
    contentWarning = ContentWarning.NSFW
    theme = "initmanga"

    source {
        lang = "vi"
        baseUrl = "https://blbattu.com"
    }

    deeplink {
        path("/truyen/..*")
    }
}
