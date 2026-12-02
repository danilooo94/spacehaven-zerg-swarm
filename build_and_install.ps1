$ErrorActionPreference = "Stop"

$ProjectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$SpaceHavenDir = "C:\Program Files (x86)\Steam\steamapps\common\SpaceHaven"
$JavaExe = Join-Path $SpaceHavenDir "jre\bin\java.exe"
$SpaceHavenJar = Join-Path $SpaceHavenDir "spacehaven.jar"
$AspectJWeaverJar = Join-Path $SpaceHavenDir "aspectjweaver-1.9.19.jar"
$AspectJInstallerJar = Join-Path $SpaceHavenDir "aspectj-1.9.19.jar"

$ToolsDir = Join-Path $ProjectRoot "tools"
$EcjJar = Join-Path $ToolsDir "ecj.jar"
$AspectJRtJar = Join-Path $ToolsDir "aspectjrt.jar"

New-Item -ItemType Directory -Force -Path $ToolsDir | Out-Null

# 1. Reutiliza ecj.jar e aspectjrt.jar de mod irmao ou extrai
$SiblingTools = "c:\Users\Dan\SpaceHaven\spacehaven-doom-demons\tools"
if (-not (Test-Path $AspectJRtJar)) {
    if (Test-Path (Join-Path $SiblingTools "aspectjrt.jar")) {
        Copy-Item (Join-Path $SiblingTools "aspectjrt.jar") $AspectJRtJar
    } else {
        Write-Host "[1/6] Extraindo aspectjrt.jar..." -ForegroundColor Cyan
        python -c "import zipfile; z=zipfile.ZipFile(r'$AspectJInstallerJar'); open(r'$AspectJRtJar','wb').write(z.read('files/lib/aspectjrt.jar'))"
    }
}
if (-not (Test-Path $EcjJar)) {
    if (Test-Path (Join-Path $SiblingTools "ecj.jar")) {
        Copy-Item (Join-Path $SiblingTools "ecj.jar") $EcjJar
    } else {
        Write-Host "[1/6] Baixando compilador Eclipse Java 8 (ecj.jar)..." -ForegroundColor Cyan
        Invoke-WebRequest -Uri "https://repo1.maven.org/maven2/org/eclipse/jdt/core/compiler/ecj/4.6.1/ecj.jar" -OutFile $EcjJar
    }
}

# 2. Gerar todos os sprites PNG isometricos 3D SDF do Enxame Zerg & Leviata
Write-Host "[2/6] Gerando sprites isometricos 3D SDF do Enxame Zerg e Leviata..." -ForegroundColor Cyan
python (Join-Path $ProjectRoot "build\generate_sprites.py")
if ($LASTEXITCODE -ne 0) {
    throw "Falha ao gerar os sprites PNG!"
}

# 3. Compilar codigo Java 8 com simbolos de debug (-g)
$BuildClassesDir = Join-Path $ProjectRoot "build\classes"
if (Test-Path $BuildClassesDir) { Remove-Item -Recurse -Force $BuildClassesDir }
New-Item -ItemType Directory -Force -Path $BuildClassesDir | Out-Null

Write-Host "[3/6] Compilando classes Java 8 contra spacehaven.jar..." -ForegroundColor Cyan
$JavaSources = Get-ChildItem -Path (Join-Path $ProjectRoot "src\mod") -Recurse -Filter "*.java" | Select-Object -ExpandProperty FullName
& $JavaExe -jar $EcjJar -1.8 -g -encoding UTF-8 -cp "$SpaceHavenJar;$AspectJRtJar" -d $BuildClassesDir $JavaSources
if ($LASTEXITCODE -ne 0) {
    throw "Falha na compilacao Java!"
}

$DestMetaInf = Join-Path $BuildClassesDir "META-INF"
New-Item -ItemType Directory -Force -Path $DestMetaInf | Out-Null
Copy-Item -Force (Join-Path $ProjectRoot "src\META-INF\aop.xml") (Join-Path $DestMetaInf "aop.xml")

# 4. Empacotar ZergSwarm.jar com caminhos POSIX ('/')
$DistJar = Join-Path $ProjectRoot "build\ZergSwarm.jar"
if (Test-Path $DistJar) { Remove-Item -Force $DistJar }

Write-Host "[4/6] Empacotando ZergSwarm.jar..." -ForegroundColor Cyan
$PackPy = Join-Path $ProjectRoot "build\pack_jar.py"
$PackCode = @"
import os, zipfile
root = r'$BuildClassesDir'
out_jar = r'$DistJar'
with zipfile.ZipFile(out_jar, 'w', zipfile.ZIP_DEFLATED) as zf:
    zf.writestr('META-INF/MANIFEST.MF', 'Manifest-Version: 1.0\r\nCreated-By: ZergSwarm Build\r\n\r\n')
    for dirpath, _, filenames in os.walk(root):
        for fn in filenames:
            full = os.path.join(dirpath, fn)
            rel = os.path.relpath(full, root).replace('\\', '/')
            zf.write(full, rel)
print('  -> Gerado:', out_jar)
"@
[System.IO.File]::WriteAllText($PackPy, $PackCode, (New-Object System.Text.UTF8Encoding($false)))
python $PackPy

# 5. Smoke-test real de Load-Time Weaving (AspectJ)
Write-Host "[5/6] Validando injecao AspectJ (Load-Time Weaving) em Ship, Monster e MonsterAI..." -ForegroundColor Cyan
$SmokeDir = Join-Path $ProjectRoot "build\smoketest"
New-Item -ItemType Directory -Force -Path $SmokeDir | Out-Null
$SmokeJava = Join-Path $SmokeDir "VerifyZergWeave.java"
$SmokeCode = @"
import java.lang.reflect.Field;
import java.lang.reflect.Method;

public class VerifyZergWeave {
    public static void main(String[] args) throws Exception {
        ClassLoader cl = VerifyZergWeave.class.getClassLoader();
        Class<?> expCls = Class.forName("fi.bugbyte.spacehaven.stuff.Explosion", false, cl);
        Class<?> shipCls = Class.forName("fi.bugbyte.spacehaven.world.Ship", false, cl);
        Class<?> monCls = Class.forName("fi.bugbyte.spacehaven.stuff.Monster", false, cl);
        Class<?> carryMonCls = Class.forName("fi.bugbyte.spacehaven.stuff.Monster`$CarryMonster", false, cl);
        Class<?> litMonCls = Class.forName("fi.bugbyte.spacehaven.stuff.Monster`$AddFulLitMonster", false, cl);
        Class<?> hiveAiCls = Class.forName("fi.bugbyte.spacehaven.ai.MonsterAI`$HiveAI", false, cl);
        Class<?> m2AiCls = Class.forName("fi.bugbyte.spacehaven.ai.MonsterAI`$Monster2AI", false, cl);
        Class<?> baseEnemyAiCls = Class.forName("fi.bugbyte.spacehaven.ai.BaseDerelictEnemyAI", false, cl);
        Class<?> areaMakerCls = Class.forName("fi.bugbyte.spacehaven.ai.MonsterAI`$AlienClaimedAreaMaker", false, cl);

        Field fs = monCls.getDeclaredField("shader");
        Field f1 = baseEnemyAiCls.getDeclaredField("target");
        Field f3 = hiveAiCls.getDeclaredField("areaMaker");
        Method m2 = areaMakerCls.getDeclaredMethod("canMake", int.class, int.class, shipCls);

        System.out.println("  -> Classes verificadas: " + expCls.getSimpleName() + ", "
            + shipCls.getSimpleName() + ", "
            + monCls.getSimpleName() + ", " + carryMonCls.getSimpleName() + ", " + litMonCls.getSimpleName()
            + ", " + hiveAiCls.getSimpleName() + ", " + m2AiCls.getSimpleName()
            + " | reflection OK: " + fs.getName() + "," + f1.getName() + "," + f3.getName()
            + "," + m2.getName());
    }
}
"@
[System.IO.File]::WriteAllText($SmokeJava, $SmokeCode, (New-Object System.Text.UTF8Encoding($false)))
& $JavaExe -jar $EcjJar -1.8 -cp "$SpaceHavenJar" -d $SmokeDir $SmokeJava
if ($LASTEXITCODE -ne 0) {
    throw "Falha ao compilar VerifyZergWeave.java!"
}
$WeaveLines = cmd /c "`"$JavaExe`" `"-javaagent:$AspectJWeaverJar`" -cp `"$DistJar;$SpaceHavenJar;$SmokeDir`" VerifyZergWeave 2>&1"
$WeaveExit = $LASTEXITCODE
$WeaveOut = ($WeaveLines -join "`n")
Write-Host $WeaveOut

$ExpectedPatterns = @(
    "Explosion\.canExplodeOn\(int,\s*int\)",
    "Ship\.update\(float\)",
    "Monster\.died\(\)",
    "CarryMonster\.draw\(",
    "HiveAI\.update\(float\)",
    "Monster2AI\.findCocoonTarget\(\)"
)
foreach ($pat in $ExpectedPatterns) {
    if ($WeaveExit -ne 0 -or $WeaveOut -notmatch $pat) {
        throw "ERRO: O AspectJ Weaver nao aplicou o advice esperado para '$pat'!"
    }
}

Copy-Item -Force $DistJar (Join-Path $ProjectRoot "mod\ZergSwarm.jar")

# 6. Instalar o mod em SpaceHaven\mods\ZergSwarm e validar XMLs e texturas
$TargetModDir = Join-Path $SpaceHavenDir "mods\ZergSwarm"
Write-Host "[6/6] Instalando mod em $TargetModDir..." -ForegroundColor Cyan
if (Test-Path $TargetModDir) { Remove-Item -Recurse -Force $TargetModDir }
New-Item -ItemType Directory -Force -Path $TargetModDir | Out-Null

Copy-Item -Recurse -Force (Join-Path $ProjectRoot "mod\*") $TargetModDir
Copy-Item -Force $DistJar (Join-Path $TargetModDir "ZergSwarm.jar")

$ValPy = Join-Path $ProjectRoot "build\validate_install.py"
$ValCode = @"
import xml.etree.ElementTree as ET, os, glob

base = r'$TargetModDir'
for rel in ('info.xml', 'library/haven.xml', 'library/texts.xml', 'library/animations.xml', 'library/textures.xml', 'patches/haven_ZergSwarm.xml'):
    ET.parse(os.path.join(base, rel))
    print('  -> XML valido:', rel)

anim_tree = ET.parse(os.path.join(base, 'library/animations.xml'))
for ap in anim_tree.findall('.//assetPos'):
    fn = ap.attrib.get('filename')
    if fn:
        p = os.path.join(base, 'textures', fn)
        assert os.path.isfile(p), f'PNG ausente referenciado por animations.xml: {fn}'

pngs = glob.glob(os.path.join(base, 'textures', '*.png'))
print(f'  -> Sprites verificados em textures/: {len(pngs)} arquivos PNG')
assert len(pngs) >= 75, f'Esperado >= 75 PNGs, encontrado {len(pngs)}'
assert os.path.isfile(os.path.join(base, 'ZergSwarm.jar')), 'JAR ausente!'
assert os.path.isfile(os.path.join(base, 'preview.png')), 'preview.png ausente!'
"@
[System.IO.File]::WriteAllText($ValPy, $ValCode, (New-Object System.Text.UTF8Encoding($false)))
python $ValPy
if ($LASTEXITCODE -ne 0) {
    throw "Falha na validacao de XMLs e texturas instaladas!"
}

$QuickLaunchFiles = Get-ChildItem -Path (Join-Path $SpaceHavenDir "mods\modloader") -Filter "quicklaunch_*" -ErrorAction SilentlyContinue
foreach ($qf in $QuickLaunchFiles) {
    Remove-Item -Force $qf.FullName
    Write-Host "  -> Cache QuickLaunch removido: $($qf.Name)" -ForegroundColor Yellow
}

Write-Host "`nConcluido! O mod 'Zerg Swarm: Leviathan & Colmeia v1.0.0' (com 75 sprites SDF customizados) esta compilado, verificado e instalado!" -ForegroundColor Green
