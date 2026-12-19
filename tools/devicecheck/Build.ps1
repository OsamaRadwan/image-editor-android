$ErrorActionPreference='Stop'
$bt=Join-Path $env:ANDROID_HOME 'build-tools\35.0.0'
$sdk=Join-Path $env:ANDROID_HOME 'platforms\android-35\android.jar'
$qa=$PSScriptRoot
$target=Join-Path $qa '..\..\qa-local\devicecheck'
python -X utf8 "$qa\prepare.py"
if($LASTEXITCODE){throw 'Fixture preparation failed'}
[void](New-Item -ItemType Directory -Force -Path "$target\classes","$target\dex")
& "$bt\aapt2.exe" link -o "$target\raw.apk" -I $sdk --manifest "$qa\AndroidManifest.xml" -A "$target\assets"
if($LASTEXITCODE){throw 'Manifest link failed'}
javac -g -encoding UTF-8 --release 11 -classpath $sdk -d "$target\classes" "$qa\Check.java"
if($LASTEXITCODE){throw 'Test compile failed'}
jar cf "$target\probe.jar" -C "$target\classes" .
if($LASTEXITCODE){throw 'JAR failed'}
& "$bt\d8.bat" --min-api 29 --lib $sdk --output "$target\dex" "$target\probe.jar"
if($LASTEXITCODE){throw 'DEX failed'}
jar uf "$target\raw.apk" -C "$target\dex" classes.dex
if($LASTEXITCODE){throw 'Adding classes failed'}
& "$bt\zipalign.exe" -f 4 "$target\raw.apk" "$target\aligned.apk"
if($LASTEXITCODE){throw 'Alignment failed'}
# This test-only package uses Android's standard local debug certificate.
& "$bt\apksigner.bat" sign --ks "$env:USERPROFILE\.android\debug.keystore" --ks-key-alias androiddebugkey --ks-pass pass:android --out "$target\probe.apk" "$target\aligned.apk"
if($LASTEXITCODE){throw 'Local test signing failed'}
& "$bt\apksigner.bat" verify --print-certs "$target\probe.apk"|Select-String 'SHA-256 digest' |Select-Object -First 1
if ($LASTEXITCODE){throw 'Invalid test package'}
& "$bt\aapt2.exe" dump badging "$target\probe.apk"|Select-String '^package:|^uses-permission:'
if($LASTEXITCODE){throw "Package inspection failed"}
Write-Output "Test APK built at $target\probe.apk"
