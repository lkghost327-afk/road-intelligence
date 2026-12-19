import xml.etree.ElementTree as ET

tree = ET.parse('C:/BuildX/ui_b_now.xml')
for elem in tree.iter('node'):
    text = elem.attrib.get('text', '')
    bounds = elem.attrib.get('bounds', '')
    if any(k in text for k in ['CONNECTED', 'DISCONNECTED', 'Scan', 'Connect', 'BUILDX', 'Peer', 'Status', 'GATT']):
        safe = text.encode('ascii', 'replace').decode()
        print(f"{safe} | {bounds}")
