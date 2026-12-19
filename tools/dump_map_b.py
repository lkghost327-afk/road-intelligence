import xml.etree.ElementTree as ET

tree = ET.parse('C:/BuildX/ui_b_map_current.xml')
print("=== Phone B Map Elements ===")
for elem in tree.iter('node'):
    text = elem.attrib.get('text', '')
    desc = elem.attrib.get('content-desc', '')
    bounds = elem.attrib.get('bounds', '')
    clickable = elem.attrib.get('clickable', '')
    if text or (clickable == 'true' and desc):
        t_safe = text.encode('ascii', 'replace').decode()
        d_safe = desc.encode('ascii', 'replace').decode()
        print(f"Text: '{t_safe}' | Desc: '{d_safe}' | Bounds: {bounds}")
