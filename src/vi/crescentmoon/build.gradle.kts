import io.github.keiyoushi.gradle.api.ContentWarning

plugins {
    alias(kei.plugins.extension)
}

keiyoushi {
    name = "Crescent Moon"
    versionCode = 0
    contentWarning = ContentWarning.NSFW

    source {
        lang = "vi"
        baseUrl {
            custom("https://crescentmoongr.top")
        }
    }

    deeplink {
        path("/manga/..*")
        path("/read/..*")
    }
}
