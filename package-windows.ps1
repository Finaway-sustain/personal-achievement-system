param([string]$Destination)

$ErrorActionPreference = 'Stop'
Push-Location $PSScriptRoot
try {
    [xml]$pom = Get-Content -Raw pom.xml
    $version = $pom.project.version -replace '-SNAPSHOT$', ''
    $name = '个人成就系统'
    $localTools = Join-Path (Split-Path $PSScriptRoot) '.tools'
    $localJdk = Join-Path $localTools 'jdk-25'
    if (Test-Path "$localJdk/bin/jpackage.exe") { $env:JAVA_HOME = $localJdk }
    $packager = Join-Path $env:JAVA_HOME 'bin/jpackage.exe'
    $localMaven = Join-Path $localTools 'apache-maven-3.9.16/bin/mvn.cmd'
    $mvn = if (Test-Path $localMaven) { $localMaven } else { (Get-Command mvn.cmd).Source }
    $localWix = Join-Path $localTools 'wix314/tools/bin'
    if (Test-Path "$localWix/candle.exe") { $env:Path = "$localWix;$env:Path" }

    if (!$Destination) { $Destination = "dist/$version" }
    $dest = $ExecutionContext.SessionState.Path.GetUnresolvedProviderPathFromPSPath($Destination)

    if (Test-Path "$dest/$name") { throw "Output already exists: $dest/$name. Choose a new -Destination." }

    $stage = New-Item -ItemType Directory -Path ("target/package-" + [guid]::NewGuid().ToString('N'))
    $inputDir = New-Item -ItemType Directory -Path "$stage/input"
    & $mvn -B package org.apache.maven.plugins:maven-dependency-plugin:3.7.0:copy-dependencies "-DincludeScope=runtime" "-DoutputDirectory=$inputDir"
    if ($LASTEXITCODE) { throw 'Maven package failed.' }
    $jar = "$($pom.project.artifactId)-$($pom.project.version).jar"
    Copy-Item -LiteralPath "target/$jar" -Destination $inputDir
    $fx = New-Item -ItemType Directory -Path "$inputDir/fx"
    Get-ChildItem "$inputDir/javafx-*-win.jar" | Move-Item -Destination $fx

    & $packager --type app-image --name $name --app-version $version --dest $dest --input $inputDir.FullName --main-jar $jar --main-class dev.achievement.app.MainApp --icon tools/app.ico --add-modules 'java.se,jdk.unsupported,jdk.crypto.ec,jdk.charsets,jdk.localedata' --java-options '-Djava.net.useSystemProxies=true' --java-options '--module-path=$APPDIR/fx' --java-options '--add-modules=javafx.controls,javafx.media' --java-options '--enable-native-access=javafx.graphics,javafx.media,ALL-UNNAMED'
    if ($LASTEXITCODE) { throw 'Application image build failed.' }

    # Keep this UUID stable across releases so Windows Installer can upgrade in place.
    & $packager --type msi --name $name --app-version $version --app-image "$dest/$name" --dest $dest --win-per-user-install --win-menu --win-menu-group $name --win-upgrade-uuid ed53ac73-0411-41c6-9d19-e8b4382fb771
    if ($LASTEXITCODE) { throw 'MSI build failed. Check that WiX is on PATH.' }
    $msi = Get-Item -LiteralPath "$dest/$name-$version.msi"
    $sha256 = (Get-FileHash -LiteralPath $msi.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
    @("product=personal-achievement-system","version=$version","size=$($msi.Length)","sha256=$sha256") |
        Set-Content -LiteralPath "$dest/update.properties" -Encoding ascii
    Write-Host "Windows distribution: $dest"
} finally {
    Pop-Location
}
