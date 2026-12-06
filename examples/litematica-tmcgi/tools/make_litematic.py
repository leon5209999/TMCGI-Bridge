"""Writes a small test .litematic (Litematica schematic version 7, MC 26.3 data version 5023): a little house for testing the TMCGI translator."""
import gzip, struct, sys, time, math

def tag_string(s):
    b = s.encode('utf-8'); return struct.pack('>H', len(b)) + b

class Compound(dict): pass
class Long(int): pass
class LongArray(list): pass

def payload(v):
    if isinstance(v, Compound):
        out = b''
        for k, x in v.items():
            out += bytes([tag_id(x)]) + tag_string(k) + payload(x)
        return out + b'\x00'
    if isinstance(v, LongArray):
        return struct.pack('>i', len(v)) + b''.join(struct.pack('>q', x) for x in v)
    if isinstance(v, list):
        if not v:
            return b'\x00' + struct.pack('>i', 0)
        return bytes([tag_id(v[0])]) + struct.pack('>i', len(v)) + b''.join(payload(x) for x in v)
    if isinstance(v, Long):
        return struct.pack('>q', v)
    if isinstance(v, int):
        return struct.pack('>i', v)
    if isinstance(v, str):
        return tag_string(v)
    raise TypeError(v)

def tag_id(v):
    if isinstance(v, Compound): return 10
    if isinstance(v, LongArray): return 12
    if isinstance(v, list): return 9
    if isinstance(v, Long): return 4
    if isinstance(v, int): return 3
    if isinstance(v, str): return 8
    raise TypeError(v)

SX, SY, SZ = 11, 8, 11
grid = {}
def put(x, y, z, name, **props): grid[(x, y, z)] = (name, tuple(sorted(props.items())))

for x in range(SX):
    for z in range(SZ):
        put(x, 0, z, 'minecraft:grass_block', snowy='false')          # biome tinted top
for x in range(1, 10):
    for z in range(1, 10):
        put(x, 1, z, 'minecraft:stone_bricks')                         # floor
for y in range(2, 5):
    for x in range(1, 10):
        for z in range(1, 10):
            if x in (1, 9) or z in (1, 9):
                corner = x in (1, 9) and z in (1, 9)
                window = y == 3 and (x in (4, 5, 6) or z in (4, 5, 6)) and not corner
                if corner:
                    put(x, y, z, 'minecraft:oak_log', axis='y')
                elif window:
                    put(x, y, z, 'minecraft:glass')
                elif z == 1 and x == 5 and y in (2, 3):
                    pass                                                # door opening
                else:
                    put(x, y, z, 'minecraft:oak_planks')
for x in range(0, SX):
    for z in range(0, SZ):
        put(x, 5, z, 'minecraft:oak_leaves', distance='1', persistent='true', waterlogged='false')   # roof, tinted
for x in range(2, 9):
    for z in range(2, 9):
        put(x, 6, z, 'minecraft:oak_leaves', distance='1', persistent='true', waterlogged='false')
put(5, 7, 5, 'minecraft:glowstone')                                     # light source on top
put(2, 0, 0, 'minecraft:water', level='0')                              # small pond in the lawn
put(3, 0, 0, 'minecraft:water', level='0')
put(3, 2, 3, 'minecraft:crafting_table')
put(7, 2, 7, 'minecraft:chest', facing='north', type='single', waterlogged='false')  # block entity: not translated yet

palette = [('minecraft:air', ())]
index = {palette[0]: 0}
for key in sorted(set(grid.values())):
    index[key] = len(palette); palette.append(key)
bits = max(2, math.ceil(math.log2(len(palette))))
volume = SX * SY * SZ
longs = [0] * math.ceil(volume * bits / 64)
for (x, y, z), state in grid.items():
    i = y * SX * SZ + z * SX + x
    value = index[state]
    start = i * bits
    li, off = divmod(start, 64)
    longs[li] |= (value << off) & ((1 << 64) - 1)
    if off + bits > 64:
        longs[li + 1] |= value >> (64 - off)
signed = LongArray([v - (1 << 64) if v >= 1 << 63 else v for v in longs])

def pal(entry):
    c = Compound(Name=entry[0])
    if entry[1]:
        c['Properties'] = Compound({k: v for k, v in entry[1]})
    return c

now = Long(int(time.time() * 1000))
region = Compound()
region['Position'] = Compound(x=0, y=0, z=0)
region['Size'] = Compound(x=SX, y=SY, z=SZ)
region['BlockStatePalette'] = [pal(p) for p in palette]
region['BlockStates'] = signed
region['TileEntities'] = [Compound(x=7, y=2, z=7, id='minecraft:chest', Items=[])]
region['Entities'] = []
region['PendingBlockTicks'] = []
region['PendingFluidTicks'] = []
meta = Compound()
meta['Name'] = 'TMCGI test house'
meta['Author'] = 'TMCGI'
meta['Description'] = 'Test for the Litematica translator: tinted grass and leaves, glass, water, logs, a glowstone and a chest.'
meta['RegionCount'] = 1
meta['TotalVolume'] = volume
meta['TotalBlocks'] = len(grid)
meta['TimeCreated'] = now
meta['TimeModified'] = now
meta['EnclosingSize'] = Compound(x=SX, y=SY, z=SZ)
root = Compound()
root['MinecraftDataVersion'] = 5023
root['Version'] = 7
root['SubVersion'] = 1
root['Metadata'] = meta
root['Regions'] = Compound(Main=region)
data = bytes([10]) + tag_string('') + payload(root)
with gzip.open(sys.argv[1], 'wb') as f:
    f.write(data)
print('palette', len(palette), 'bits', bits, 'blocks', len(grid), 'longs', len(longs))
