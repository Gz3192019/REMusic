import sys, struct

def parse(path, want=None):
    b = open(path, 'rb').read()
    i = 8
    cp = {}
    n = struct.unpack('>H', b[i:i+2])[0]; i += 2
    k = 1
    while k < n:
        tag = b[i]; i += 1
        if tag == 1:
            ln = struct.unpack('>H', b[i:i+2])[0]; i += 2
            cp[k] = b[i:i+ln].decode('utf-8', 'replace'); i += ln
        elif tag in (7, 8, 16, 19, 20):
            cp[k] = ('ref', struct.unpack('>H', b[i:i+2])[0]); i += 2
        elif tag in (15,):
            i += 3
        elif tag in (3, 4, 9, 10, 11, 12, 17, 18):
            i += 4
        elif tag in (5, 6):
            i += 8; k += 1
        k += 1
    def utf(idx):
        v = cp.get(idx)
        if isinstance(v, tuple):
            return utf(v[1])
        return v or '?'
    i += 6  # access, this, super
    ic = struct.unpack('>H', b[i:i+2])[0]; i += 2 + ic * 2
    fc = struct.unpack('>H', b[i:i+2])[0]; i += 2
    for _ in range(fc):
        i += 6
        ac = struct.unpack('>H', b[i:i+2])[0]; i += 2
        for _ in range(ac):
            i += 2
            ln = struct.unpack('>I', b[i:i+4])[0]; i += 4 + ln
    mc = struct.unpack('>H', b[i:i+2])[0]; i += 2
    for _ in range(mc):
        acc, ni, di = struct.unpack('>HHH', b[i:i+6]); i += 6
        ac = struct.unpack('>H', b[i:i+2])[0]; i += 2
        for _ in range(ac):
            i += 2
            ln = struct.unpack('>I', b[i:i+4])[0]; i += 4 + ln
        name, desc = utf(ni), utf(di)
        if want is None or want.lower() in name.lower():
            print(f"{name}{desc}")

if __name__ == '__main__':
    parse(sys.argv[1], sys.argv[2] if len(sys.argv) > 2 else None)
