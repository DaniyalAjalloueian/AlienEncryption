# 👽 AlienEncryption

**Secure. Private. Cross-Platform.**

AlienEncryption is a cross-platform encryption application designed to provide secure file encryption, decryption, and cryptographic operations through modern and intuitive interfaces.

AlienEncryption is available on the web, on Android, and as a native desktop app for Windows, macOS, and Linux.

---

## 🚀 Platforms

| Platform | Technology | Status |
|---|---|---|
| 🌐 Web | HTML, CSS, JavaScript | <span>Completed</span> |
| 📱 Android | Kotlin | Completed |
| 🖥️ Desktop | Rust + GPUI | Available |

### 🌐 Web
A browser-based version that provides encryption functionality without requiring installation.

### 📱 Android
A fully native Android application developed using Kotlin.

### 🖥️ Desktop
A native desktop application built with Rust and GPUI.

[Download AlienEncryption for desktop](https://github.com/DaniyalAjalloueian/AlienEncryption/releases/latest) and choose the file for your operating system under **Assets**.

Available builds:
- Windows 10/11
- macOS
- Linux

---

## 🔐 Cryptography

AlienEncryption is designed around established cryptographic algorithms and libraries.

Cryptographic components include:

- **AES-256-GCM** — Authenticated symmetric encryption.
- **PBKDF2** — Password-based key derivation.
- **SHA-256** — Cryptographic hashing.
- **HKDF** — Key derivation.
- **RSA** — Asymmetric cryptography.
- **ECDH (P-256)** — Elliptic-curve key exchange.
- **ML-KEM** — Post-quantum key encapsulation.

Additional functionality:
- File encryption and decryption
- Password-based encryption
- Key generation and management
- QR code support
- File compression and archive support

---

## 🏗️ Architecture

AlienEncryption uses platform-specific implementations to provide native experiences on each platform.

```text
AlienEncryption/
│
├── apps/
│   ├── desktop/             # Rust + GPUI
│   ├── android/             # Native Kotlin
│   └── web/                 # HTML / CSS / JavaScript
│
├── crates/
│   ├── encryption-core/     # Shared Rust cryptography
│   ├── encryption-android/  # Android Rust integration (optional)
│   └── encryption-wasm/     # WebAssembly integration (optional)
│
├── shared/
│   ├── test-vectors/
│   └── fixtures/
│
├── docs/
│   ├── ARCHITECTURE.md
│   └── ALGORITHMS.md
│
└── .github/
    └── workflows/
```

The Android application is implemented independently in Kotlin. The desktop application uses Rust and GPUI, while the web application uses web technologies.

---

## 🛠️ Technology Stack

| Component | Technology |
|---|---|
| Desktop | Rust |
| Desktop UI | GPUI |
| Android | Kotlin |
| Web | HTML, CSS, JavaScript |
| Web Hosting | GitHub Pages |
| Desktop Build System | Cargo |
| CI/CD | GitHub Actions |

---

## 💻 Desktop Development

### Prerequisites

- Rust and Cargo
- Visual Studio C++ Build Tools on Windows
- Xcode Command Line Tools on macOS
- C/C++ build toolchain on Linux

### Clone the repository

```bash
git clone https://github.com/DaniyalAjalloueian/AlienEncryption.git
cd AlienEncryption
```

### Check the Rust workspace

```bash
cargo check --workspace
```

### Run the desktop application

```bash
cd apps/desktop
cargo run
```

---

## 🌍 Web Application

The web application is deployed through GitHub Pages.

**Website:**  
https://daniyalajalloueian.github.io/AlienEncryption/

---

## 🔒 Security

Security is a primary design objective.

- Use established cryptographic libraries.
- Avoid custom cryptographic primitives.
- Use cryptographically secure random number generation.
- Authenticate encrypted data.
- Apply secure key derivation practices.
- Protect sensitive key material.
- Use memory zeroization where appropriate.

**Security Notice:** The project is under active development and has not undergone an independent security audit. Do not rely on it for protecting critical data until the implementation has been reviewed and audited.

---

## 📄 License

This project is licensed under the MIT License. See [LICENSE](LICENSE) for details.

---

<p align="center">
  <strong>AlienEncryption</strong><br>
  Privacy across platforms. Security by design.
</p>
