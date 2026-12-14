// Playlists in and out of Podium (D-114): M3U, CSV (Exportify's too), text lists, Spotify's data download
// and public links, read leniently; the matching of a described song to one that plays here; and the import
// that writes each playlist once. Ported from AETHER (GPL-3.0). Pure Kotlin: the app brings the files, the
// network, and the shelves the playlists go to.
plugins {
    alias(libs.plugins.podium.jvm.library)
}

dependencies {
    api(project(":core:model"))
    api(project(":core:common"))
    // The catalogue it searches, and the rules for what's the same recording (D-17) every matcher in Podium keeps.
    api(project(":sources:api"))
    implementation(libs.kotlinx.serialization.json)
}
