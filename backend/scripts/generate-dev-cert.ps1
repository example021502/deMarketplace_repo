# Creates a self-signed TLS keystore for LOCAL DEVELOPMENT so the API can serve https://localhost:8443.
# Never use this certificate outside your own machine - production uses a certificate from a real CA.
#   usage:  powershell -ExecutionPolicy Bypass -File scripts/generate-dev-cert.ps1 [-Password <pw>]
param(
    [string]$Password = "changeit",
    [string]$OutDir = (Join-Path $PSScriptRoot "..\certs")
)

$keytool = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME "bin\keytool.exe" } else { "keytool" }
New-Item -ItemType Directory -Force $OutDir | Out-Null
$store = Join-Path $OutDir "dev-keystore.p12"
if (Test-Path $store) { Write-Host "Keystore already exists: $store (delete it to regenerate)"; exit 0 }

# SANs cover the desktop, the Android emulator (10.0.2.2) and a LAN device if you add its IP below.
& $keytool -genkeypair -alias demarket -keyalg RSA -keysize 2048 -validity 365 `
    -storetype PKCS12 -keystore $store -storepass $Password -keypass $Password `
    -dname "CN=localhost, OU=Dev, O=deMarket, C=ZW" `
    -ext "SAN=dns:localhost,ip:127.0.0.1,ip:10.0.2.2"

Write-Host "Created $store"
Write-Host "Set SSL_KEYSTORE_PASSWORD=$Password (or the password you passed) in your environment / .env"
