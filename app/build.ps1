# Compilation hors ligne. Le paquet produit ici est non signé.
$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
$jdkBefore = $env:JAVA_HOME
$pathBefore = $env:Path
function Assert-LoungeStep {
    if ($LASTEXITCODE -ne 0) { throw "Échec de la compilation ($LASTEXITCODE)" }
}
try {
    $root = if ($env:KAME_TOOLS) { $env:KAME_TOOLS } else { Join-Path $PSScriptRoot ../tools }
    $root = (Resolve-Path -LiteralPath $root).Path
    $env:JAVA_HOME = (Get-Item "$root/jdk*" -Exclude *.zip).FullName
    $env:Path = "$env:JAVA_HOME\bin;$root\android-14;$env:Path"
    $api = (Resolve-Path -LiteralPath "$root/android-34/android.jar").Path
    $version = ([xml](Get-Content -Raw AndroidManifest.xml)).manifest.GetAttribute('versionName','http://schemas.android.com/apk/res/android')
    if ($version -notmatch '^\d+(\.\d+)+$') { throw 'Version Android inattendue' }

    $work = Join-Path $PSScriptRoot ("build/" + [guid]::NewGuid().ToString('N'))
    $classes = Join-Path $work classes
    New-Item -ItemType Directory -Path $classes -Force | Out-Null
    $app = (Get-ChildItem -File *.java -Exclude *Test.java).FullName
    javac -encoding UTF-8 --release 8 -cp $api -d $classes $app
    Assert-LoungeStep
    jar cf "$work/code.jar" -C $classes local
    Assert-LoungeStep
    d8 --min-api 26 --lib $api --output $work "$work/code.jar"
    Assert-LoungeStep
    aapt package -f -M AndroidManifest.xml -S res -I $api -F "$work/raw.apk"
    Assert-LoungeStep
    $out = Join-Path $PSScriptRoot "build/Kame-Lounge-v$version-unsigned.apk"
    Push-Location $work
    try {
        aapt add raw.apk classes.dex
        Assert-LoungeStep
        zipalign -f 4 raw.apk $out
        Assert-LoungeStep
        zipalign -c 4 $out
        Assert-LoungeStep
    } finally { Pop-Location }
    Get-FileHash -LiteralPath $out -Algorithm SHA256
} finally {
    $env:JAVA_HOME = $jdkBefore
    $env:Path = $pathBefore
    Pop-Location
}

