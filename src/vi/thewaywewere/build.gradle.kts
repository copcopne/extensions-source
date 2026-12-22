import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "TheWayWeWere"
    versionCode = 0
    contentWarning = ContentWarning.NSFW

    source {
        lang = "vi"
        baseUrl = "https://twwwere.com"
    }

    deeplink {
        path("/..*")
    }
}
