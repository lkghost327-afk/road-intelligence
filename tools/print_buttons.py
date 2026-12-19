import xml.etree.ElementTree as ET

for name, path in [('Phone A', 'C:/BuildX/ui_a_v2v_buttons.xml'), ('Phone B', 'C:/BuildX/ui_b_v2v_scrolled.xml')]:
    print(f"=== {name} ===")
    try:
        tree = ET.parse(path)
        for elem in tree.iter('node'):
            text = elem.attrib.get('text', '')
            bounds = elem.attrib.get('bounds', '')
            if any(k in text for k in ['User Report', 'Camera AI', 'Diagnostic']):
                safe_text = text.encode('ascii', 'replace').decode()
                print(f"Text: {safe_text} | Bounds: {bounds}")
    except Exception as e:
        print(f"Error {name}: {e}")
