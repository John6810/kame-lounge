$ErrorActionPreference='Stop'
Set-Location $PSScriptRoot
$tools=if($env:KAME_TOOLS){$env:KAME_TOOLS}else{Join-Path $PSScriptRoot ../tools}
$jdk=(Get-Item "$tools/jdk*" -Exclude *.zip).FullName
& "$jdk/bin/javac.exe" -encoding UTF-8 --release 17 -d checks Navigation.java NavigationTest.java Catalog.java CatalogTest.java
if($LASTEXITCODE){throw 'Compilation des tests'}
foreach($test in 'CatalogTest','NavigationTest'){
 & "$jdk/bin/java.exe" -ea -cp checks "local.kame.cinema.$test"
 if($LASTEXITCODE){throw $test}
}
