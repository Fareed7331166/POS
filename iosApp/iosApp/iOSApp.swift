import SwiftUI
import FirebaseCore

@main
struct iOSApp: App {
    init() {
        // Reads GoogleService-Info.plist added to the iosApp target.
        FirebaseApp.configure()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
