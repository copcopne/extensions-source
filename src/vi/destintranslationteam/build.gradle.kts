import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "Destin Translation Team"
    versionCode = 0
    contentWarning = ContentWarning.NSFW
    theme = "initmanga"

    source {
        lang = "vi"
        baseUrl = "https://deiunghe.com"
    }

    deeplink {
        path("/truyen/..*")
    }
}
