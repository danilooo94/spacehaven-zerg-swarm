import os, zipfile
root = r'C:\Users\Dan\SpaceHaven\spacehaven-zerg-swarm\build\classes'
out_jar = r'C:\Users\Dan\SpaceHaven\spacehaven-zerg-swarm\build\ZergSwarm.jar'
with zipfile.ZipFile(out_jar, 'w', zipfile.ZIP_DEFLATED) as zf:
    zf.writestr('META-INF/MANIFEST.MF', 'Manifest-Version: 1.0\r\nCreated-By: ZergSwarm Build\r\n\r\n')
    for dirpath, _, filenames in os.walk(root):
        for fn in filenames:
            full = os.path.join(dirpath, fn)
            rel = os.path.relpath(full, root).replace('\\', '/')
            zf.write(full, rel)
print('  -> Gerado:', out_jar)