param([switch]$Watch, [string]$Output = "build/intent-model")
$ErrorActionPreference = 'Stop'
Push-Location (Resolve-Path "$PSScriptRoot/../..")
try {
    if (!$env:JAVA_HOME) { $env:JAVA_HOME = 'D:\ENV\jdk\jdk-17.0.20.1+1' }
    if (!$env:GRADLE_USER_HOME) { $env:GRADLE_USER_HOME = 'D:\ENV\gradle-cache' }
    $cpFile = 'build/classpath/runClient_minecraftClasspath.txt'
    $main = 'build/classes/java/main'
    $src = 'com/lanzr/hexblade/client'
    if (!(Test-Path $cpFile) -or !(Test-Path "$main/$src/IntentClient.class")) {
        & .\gradlew.bat --offline classes prepareRunClient
        if ($LASTEXITCODE -ne 0) { throw 'Could not prepare the development classpath.' }
    }
    $out = (New-Item -ItemType Directory -Force $Output).FullName
    $classes = (New-Item -ItemType Directory -Force build/intent-model/classes).FullName
    $classpath = @($classes, (Resolve-Path $main).Path) + (Get-Content $cpFile)
    $arguments = "build/intent-model/classpath.args"
    [IO.File]::WriteAllText((Join-Path $PWD $arguments), ('-cp "' + ($classpath -join ';').Replace('\','/') + '"'))
    $sources = @("src/main/java/$src/IntentAvatar.java","src/main/java/$src/IntentBurst.java","src/main/java/$src/IntentMesh.java","src/main/java/$src/IntentClient.java","$PSScriptRoot/Preview.java")
    $template = "$PSScriptRoot/viewer.html"
    $stamp = ''
    do {
        $current = ((Get-Item ($sources + $template)).LastWriteTimeUtc.Ticks -join ',')
        if ($current -ne $stamp) {
            $stamp = $current
            $timer = [Diagnostics.Stopwatch]::StartNew()
            & "$env:JAVA_HOME/bin/javac.exe" "@$arguments" -proc:none -encoding UTF-8 -d $classes $sources
            if ($LASTEXITCODE -eq 0) {
                & "$env:JAVA_HOME/bin/java.exe" "@$arguments" "-Djava.awt.headless=true" com.lanzr.hexblade.client.Preview $out $template
            }
            if ($LASTEXITCODE -eq 0) {
                Write-Host ("{0:N1}s  {1}\index.html" -f $timer.Elapsed.TotalSeconds, $out)
            } elseif (!$Watch) { throw "Preview failed" }
        }
        if ($Watch) { Start-Sleep -Milliseconds 500 }
    } while ($Watch)
} finally { Pop-Location }
