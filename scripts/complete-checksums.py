#!/usr/bin/env python3
"""Adds dependencies to gradle/verification-metadata.xml that Gradle's --write-verification-metadata leaves out
(some parent POMs and BOMs). Usage: complete-checksums.py <gradle user home of a full build>
Every added file is compared with the checksum published by its repository first."""
import glob, hashlib, os, subprocess, sys
import xml.etree.ElementTree as ET

FILE = 'gradle/verification-metadata.xml'
NS = 'https://schema.gradle.org/dependency-verification'
ET.register_namespace('', NS)
ET.register_namespace('xsi', 'http://www.w3.org/2001/XMLSchema-instance')
tree = ET.parse(FILE)
components = tree.getroot().find(f'{{{NS}}}components')
known = {(c.get('group'), c.get('name'), c.get('version')): c for c in components}
added = 0
for path in sorted(glob.glob(sys.argv[1] + '/caches/modules-2/files-2.1/*/*/*/*/*')):
    group, name, version, _, file = path.split('/')[-5:]
    c = known.get((group, name, version))
    if c is not None and any(a.get('name') == file for a in c): continue
    data = open(path, 'rb').read()
    google = group.split('.')[0] == 'androidx' or group.startswith(('com.android', 'com.google.testing.platform'))
    base = 'https://dl.google.com/dl/android/maven2/' if google else 'https://repo.maven.apache.org/maven2/'
    url = f"{base}{group.replace('.', '/')}/{name}/{version}/{file}.sha1"
    sha1 = subprocess.run(['curl', '-sSfL', url], capture_output=True, text=True).stdout.split()
    if not sha1 or sha1[0] != hashlib.sha1(data).hexdigest(): sys.exit(f'checksum mismatch or missing: {url}')
    if c is None:
        c = known[group, name, version] = ET.SubElement(components, f'{{{NS}}}component', group=group, name=name, version=version)
    a = ET.SubElement(c, f'{{{NS}}}artifact', name=file)
    ET.SubElement(a, f'{{{NS}}}sha256', value=hashlib.sha256(data).hexdigest(), origin='Matches checksum published by the repository')
    added += 1
    print('added', group, file)
components[:] = sorted(components, key=lambda c: (c.get('group'), c.get('name'), c.get('version')))
ET.indent(tree, '   ')
tree.write(FILE, encoding='UTF-8', xml_declaration=True)
print(added, 'added')
