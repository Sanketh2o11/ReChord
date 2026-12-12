from pathlib import Path as P
import xml.etree.ElementTree as ET
import re
for mod in ['app','wearos','tv']:
 g=P(mod+'/build.gradle.kts').read_text()
 assert 'namespace = "com.music.bitchord' in g
 assert 'applicationId = "io.github.sanketh2o11.rechord' in g,mod
 for p in P(mod+'/src/main/res').glob('values*/*.xml'):
  for e in ET.parse(p).getroot().findall('string'):
   assert not re.search(r'\bBitChord\b',''.join(e.itertext())),(p,e.get('name'))
assert 'Sanketh2o11/ReChord/releases/latest' in next(P('app/src').rglob('AppUpdateChecker.kt')).read_text()
assert P('docs/rechord-banner.png').is_file()
print('PASS Android identity, strings, update feed, banner')