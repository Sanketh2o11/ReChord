from pathlib import Path
import xml.etree.ElementTree as ET
import re
main = Path(__file__).resolve().parents[1] / 'app/src/main'
a = '{http://schemas.android.com/apk/res/android}'
icons = {el.get(a+'name').removeprefix('.'): el.get(a+'icon') for el in ET.parse(main/'AndroidManifest.xml').iter('activity-alias') if '.Launcher' in el.get(a+'name')}
source = (main/'java/com/music/bitchord/AppIcon.kt').read_text()
choices = re.findall(r'^    \w+\("(Launcher\w+)", R.mipmap.(\w+)', source, re.M)
assert len(choices) == 9, choices
labels = set(re.findall(r'R\.string\.(app_icon_\w+)', source))
assert len(labels) == len(choices)
for path in sorted((main / 'res').glob('values*/strings.xml')):
    keys = {s.attrib['name'] for s in ET.parse(path).iter('string')
            if s.get('name', '').startswith('app_icon_')}
    assert not keys - labels, (path, sorted(keys - labels))
    if path.parent.name == 'values':
        assert labels == keys, (path, sorted(labels - keys))
assert len(icons) == 23 and len(set(icons.values())) == 9
for alias, resource in choices:
    assert icons[alias] == '@mipmap/' + resource
    assert ET.parse(main/f'res/mipmap-anydpi/{resource}.xml').getroot().tag == 'adaptive-icon'
for alias, resource in icons.items():
    assert alias in source, alias
    base = re.sub('Samsung|Pixel', '', alias).replace('LauncherGlass', 'LauncherGlassLight') if alias.endswith('Glass') else re.sub('Samsung|Pixel', '', alias)
    assert resource == icons[base], alias
print('Nine adaptive choices; all 23 launcher components accounted for.')
