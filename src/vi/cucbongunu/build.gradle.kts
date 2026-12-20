import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "Cucbongunu"
    versionCode = 0
    contentWarning = ContentWarning.NSFW

    source {
        lang = "vi"
        baseUrl = "https://cucbongunu.com"
    }

    deeplink {
        path("/truyen-tranh/..*")
    }
}
