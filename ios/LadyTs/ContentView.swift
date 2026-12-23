import SwiftUI
import WebKit

struct ContentView: View {
    private let targetURL = URL(string: "https://davidcoert7-byte.github.io/LadyT-s-Take-Aways/")!
    @State private var webView: WKWebView? = nil

    var body: some View {
        ZStack(alignment: .bottomTrailing) {
            WebView(url: targetURL, webView: $webView)
                .ignoresSafeArea()

            Button(action: {
                let js = """
                (function() {
                    var cart = document.getElementById('cart') || document.querySelector('#cart-section') || document.querySelector('.cart') || document.querySelector('[href*="cart"]');
                    if (cart) {
                        cart.scrollIntoView({behavior: 'smooth'});
                    } else {
                        window.location.hash = 'cart';
                    }
                })();
                """
                webView?.evaluateJavaScript(js, completionHandler: nil)
            }) {
                HStack(spacing: 6) {
                    Text("🛒")
                    Text("View Cart")
                        .font(.system(size: 16, weight: .bold))
                }
                .padding(.horizontal, 18)
                .padding(.vertical, 14)
                .background(Color(red: 230/255, green: 81/255, blue: 0/255))
                .foregroundColor(.white)
                .cornerRadius(28)
                .shadow(color: Color.black.opacity(0.3), radius: 6, x: 0, y: 3)
            }
            .padding(.trailing, 20)
            .padding(.bottom, 24)
        }
    }
}

#Preview {
    ContentView()
}
