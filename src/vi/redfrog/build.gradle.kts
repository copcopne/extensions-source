import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "Red Frog"
    versionCode = 0
    contentWarning = ContentWarning.NSFW

    source {
        lang = "vi"
        baseUrl = "https://redfrog1234.wordpress.com"
    }

    deeplink {
        path("/..*")
    }
}
