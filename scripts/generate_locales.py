#!/usr/bin/env python3
"""
scripts/generate_locales.py
Generates full values-hi/strings.xml.
"""
import xml.etree.ElementTree as ET
import re

from build_all_translations import translate_text, FMT_PATTERN

def process_file(lang, out_path):
    tree = ET.parse('app/src/main/res/values/strings.xml')
    root = tree.getroot()
    
    # We will build output XML as string lines to keep comments and structure clean
    out_lines = ['<?xml version="1.0" encoding="utf-8"?>', '<resources>']
    
    with open('app/src/main/res/values/strings.xml', 'r', encoding='utf-8') as f:
        lines = f.readlines()
        
    in_plurals = False
    current_plurals_name = None
    
    for line in lines:
        stripped = line.strip()
        if stripped.startswith('<?xml') or stripped.startswith('<resources') or stripped.startswith('</resources>'):
            continue
            
        if stripped.startswith('<!--'):
            out_lines.append(line.rstrip())
            continue
            
        # Check string element
        m_str = re.match(r'^(\s*)<string\s+name="([^"]+)"([^>]*)>(.*)</string>$', line)
        if m_str:
            indent, name, extra_attrs, content = m_str.groups()
            trans = translate_text(content, lang)
            # Ensure apostrophes are escaped in Android string resources
            trans_escaped = trans.replace("'", "\\'") if "\\'" not in trans else trans
            out_lines.append(f'{indent}<string name="{name}"{extra_attrs}>{trans_escaped}</string>')
            continue
            
        # Check plurals opening
        m_pl_open = re.match(r'^(\s*)<plurals\s+name="([^"]+)"([^>]*)>', line)
        if m_pl_open:
            in_plurals = True
            indent, current_plurals_name, extra_attrs = m_pl_open.groups()
            out_lines.append(f'{indent}<plurals name="{current_plurals_name}"{extra_attrs}>')
            continue
            
        # Check plurals closing
        if in_plurals and '</plurals>' in stripped:
            in_plurals = False
            out_lines.append(line.rstrip())
            continue
            
        # Check plurals item
        if in_plurals:
            m_item = re.match(r'^(\s*)<item\s+quantity="([^"]+)"([^>]*)>(.*)</item>$', line)
            if m_item:
                indent, qty, extra_attrs, content = m_item.groups()
                trans = translate_text(content, lang)
                trans_escaped = trans.replace("'", "\\'") if "\\'" not in trans else trans
                out_lines.append(f'{indent}<item quantity="{qty}"{extra_attrs}>{trans_escaped}</item>')
                continue
                
        # Empty lines or other tags
        out_lines.append(line.rstrip())
        
    out_lines.append('</resources>')
    
    with open(out_path, 'w', encoding='utf-8') as f:
        f.write('\n'.join(out_lines) + '\n')
        
    print(f"Generated {out_path} ({len(out_lines)} lines)")

if __name__ == '__main__':
    import sys
    if '--force-overwrite' not in sys.argv:
        print("WARNING: This script OVERWRITES values-hi/strings.xml!")
        print("Native-speaker edits will be lost. To execute, pass: --force-overwrite")
        sys.exit(1)
    process_file('hi', 'app/src/main/res/values-hi/strings.xml')

