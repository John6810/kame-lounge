$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    $tools = if ($env:KAME_TOOLS) { $env:KAME_TOOLS } else { Join-Path $PSScriptRoot ../tools }
    $tools = (Resolve-Path -LiteralPath $tools).Path
    $jdk = (Get-Item "$tools/jdk*" -Exclude *.zip).FullName
    $api = (Resolve-Path -LiteralPath "$tools/android-34/android.jar").Path
    $destination = Join-Path $PWD 'checks'
    $ui = Join-Path $destination 'desktop'
    $main = Join-Path $destination 'app'
    $suites = Get-ChildItem -File *Test.java
    $app = (Get-ChildItem -File *.java -Exclude *Test.java).FullName
    $harness = (Get-ChildItem -Path desktop -Recurse -File -Filter '*.java').FullName
    & "$jdk/bin/javac.exe" -encoding UTF-8 --release 8 -cp $api -d $main $app
    if ($LASTEXITCODE) {throw 'Compilation Android'}
    & "$jdk/bin/javac.exe" -encoding UTF-8 --release 8 -cp "$main;$api" -d $ui $suites.FullName $harness
    if ($LASTEXITCODE) {throw 'Compilation des tests'}
    $pcSuites = (Get-ChildItem -Path 'desktop/local/kame/cinema' -Filter '*Test.java' -File).BaseName
    foreach ($test in $suites.BaseName + @($pcSuites)) {
        & "$jdk/bin/java.exe" -ea '-Dfile.encoding=UTF-8' '-Djava.awt.headless=true' -cp "$ui;$main;$api" "local.kame.cinema.$test"
        if ($LASTEXITCODE) {throw $test}
    }
} finally {Pop-Location}
