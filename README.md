# Burd Proxy (Android)

Android VPN client powered by AmneziaWG 3.1. It imports a standard AmneziaWG
`.conf` file, stores it encrypted with Android Keystore, and runs the tunnel
through Android's `VpnService`. The app no longer uses Cloudflare WARP MASQUE
or usque.

## Build

Clone this repository with its AWG backend and native-tool submodules:

```sh
git clone --recurse-submodules https://github.com/Nikita-ui28/burd.proxy.git
cd burd.proxy
gradle :app:assembleDebug
```

The GitHub Actions workflow builds the same debug APK and publishes it as the
`awg-vpn-debug-apk` artifact.

Pushing a version tag such as `v2.0` also creates a GitHub Release and attaches
the ready-to-install APK to it.

## Use

1. Export an AmneziaWG 3.1 client configuration (`.conf`) from your VPN server.
2. Import it in the app and approve Android's VPN permission prompt.
3. Tap **Подключить** to start the tunnel; use **Остановить VPN** or the
   persistent notification to stop it.

The imported configuration contains private keys and is stored encrypted.
It is not written to the app's files in plaintext.

The AWG Android backend is included as a pinned submodule from
[amnezia-vpn/amneziawg-android](https://github.com/amnezia-vpn/amneziawg-android);
its tunnel module builds the AWG 3.1.5 userspace engine and configuration
parser for Android.
