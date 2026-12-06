import AuthenticationServices
import Shared
import UIKit

// Anmeldung mit Apple (nativ) und über den System-Browser (Google) für den gemeinsamen Code.
final class SocialBridge: NSObject, IosSocialBridge, ASAuthorizationControllerDelegate,
    ASAuthorizationControllerPresentationContextProviding, ASWebAuthenticationPresentationContextProviding {

    static let shared = SocialBridge()
    private var appleDone: ((IosAppleErgebnis) -> Void)?
    private var webSession: ASWebAuthenticationSession?

    static func install() { IosSocialKt.installSocialBridge(bridge: shared) }

    private var fenster: ASPresentationAnchor {
        UIApplication.shared.connectedScenes.compactMap { ($0 as? UIWindowScene)?.keyWindow }.first ?? ASPresentationAnchor()
    }

    func presentationAnchor(for controller: ASAuthorizationController) -> ASPresentationAnchor { fenster }
    func presentationAnchor(for session: ASWebAuthenticationSession) -> ASPresentationAnchor { fenster }

    // MARK: Apple

    func signInWithApple(nonce: String, done: @escaping (IosAppleErgebnis) -> Void) {
        appleDone = done
        let request = ASAuthorizationAppleIDProvider().createRequest()
        request.requestedScopes = [.fullName, .email]
        request.nonce = nonce
        let controller = ASAuthorizationController(authorizationRequests: [request])
        controller.delegate = self
        controller.presentationContextProvider = self
        controller.performRequests()
    }

    func authorizationController(controller: ASAuthorizationController, didCompleteWithAuthorization authorization: ASAuthorization) {
        let c = authorization.credential as? ASAuthorizationAppleIDCredential
        let text = { (d: Data?) in d.flatMap { String(data: $0, encoding: .utf8) } }
        appleDone?(IosAppleErgebnis(
            idToken: text(c?.identityToken),
            authCode: text(c?.authorizationCode),
            vorname: c?.fullName?.givenName ?? "",
            nachname: c?.fullName?.familyName ?? "",
            abgebrochen: false
        ))
        appleDone = nil
    }

    func authorizationController(controller: ASAuthorizationController, didCompleteWithError error: Error) {
        let abgebrochen = (error as? ASAuthorizationError)?.code == .canceled
        NSLog("SocialBridge: Apple-Anmeldung: %@", "\(error)")
        appleDone?(IosAppleErgebnis(idToken: nil, authCode: nil, vorname: "", nachname: "", abgebrochen: abgebrochen))
        appleDone = nil
    }

    // MARK: Browser

    func openAuthSession(url: String) {
        guard let adresse = URL(string: url) else { return }
        let session = ASWebAuthenticationSession(url: adresse, callbackURLScheme: "smhapp") { [weak self] callback, _ in
            if let callback { IosPushKt.onDeepLink(url: callback.absoluteString) }
            self?.webSession = nil
        }
        session.presentationContextProvider = self
        webSession = session
        session.start()
    }
}
