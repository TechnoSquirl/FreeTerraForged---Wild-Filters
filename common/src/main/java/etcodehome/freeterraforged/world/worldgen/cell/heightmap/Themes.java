package etcodehome.freeterraforged.world.worldgen.cell.heightmap;

import java.util.concurrent.ConcurrentHashMap;

import etcodehome.freeterraforged.world.worldgen.cell.Cell;
import etcodehome.freeterraforged.world.worldgen.cell.terrain.region.ZoneMap;

/**
 * Lands out of a story: in a world of zones (ZoneMap) some zones have a theme, with land, ground and biomes of their own
 * (ThemeGround, ThemeBiome) and one thing to see from afar. Which theme a zone may have follows the climate at its middle.
 * The land takes the place of a real place's (RealLand), so rivers are planned on it and carved through it like any other.
 */
public final class Themes {
   public static final int NONE = 0, BLOSSOM = 1, ASHEN = 2, RED = 3, GLOOM = 4, ELDER = 5, GOLD = 6, GLOWCAP = 7;

   /** The climate's temperature, 0 to 1, or NaN while it is not known. */
   public interface Warmth {
      float at(int x, int z);
   }

   /** One zone: its theme, its middle, and a number of its own. */
   public record Zone(int kind, float x, float z, int salt, float room) {
   }

   private static final Zone PLAIN = new Zone(NONE, 0.0F, 0.0F, 0, 0.0F);
   private static final ThreadLocal<Cell> CELL = ThreadLocal.withInitial(Cell::new);

   private final ZoneMap zones;
   private final Warmth warmth;
   private final int seed;
   private final float unit, sea, size;
   private final boolean moods;
   private final ConcurrentHashMap<Long, Zone> known = new ConcurrentHashMap<>();

   public Themes(ZoneMap zones, Warmth warmth, int seed, float unit, float water) {
      this.zones = zones;
      this.warmth = warmth;
      this.seed = seed;
      this.unit = unit;
      this.sea = water / unit;
      this.size = zones.zones().size();
      this.moods = "moods".equals(zones.zones().set());
   }

   /** Whether these are the four moods (Zones.set), not the first three themes. */
   public boolean moods() {
      return this.moods;
   }

   public void clear() {
      this.known.clear();
   }

   public Zone zone(float centreX, float centreZ) {
      int i = (int)Math.floor(centreX / this.size), j = (int)Math.floor(centreZ / this.size);
      long key = (long)i << 32 ^ j & 0xFFFFFFFFL;
      Zone zone = this.known.get(key);
      if (zone == null) {
         float[] middle = this.zones.middle(centreX, centreZ);
         float t = this.warmth.at((int)middle[0], (int)middle[1]);
         int kind = this.kind(i, j, t);
         float room = this.zones.room(centreX, centreZ);
         if (kind == ASHEN && room < 800.0F) {
            // the mountain would be cut off by the zone's border
            kind = NONE;
         }
         zone = kind == NONE ? PLAIN : new Zone(kind, middle[0], middle[1], this.seed * 31 + i * 7919 + j * 104729, room);
         if (!Float.isNaN(t)) {
            this.known.put(key, zone);
         }
      }
      return zone;
   }

   private int kind(int i, int j, float t) {
      if (Float.isNaN(t)) {
         return NONE;
      }
      if (this.moods) {
         // (a thing to come upon: most zones are the country as it is)
         if (hash(i, j, this.seed + 17) > RARE) {
            return NONE;
         }
         // (by fifths, so that no two alike touch, not even at a corner)
         int of = Math.floorMod(i + 2 * j + (int)(hash(5, 9, this.seed) * 4096.0F), 5);
         return t > 0.66F ? NONE : of == 0 ? t > 0.30F ? GLOOM : NONE : of == 1 ? t > 0.36F ? ELDER : NONE : of == 2 ? t > 0.32F ? GOLD : NONE : of == 3 && t > 0.40F ? GLOWCAP : NONE;
      }
      // (by sevenths: two zones of one theme never lie side by side)
      int part = Math.floorMod(i + 3 * j + (int)(hash(5, 9, this.seed) * 4096.0F), 7);
      if (part == 0 || part == 2) {
         // (blossom and cherry are mild country: none by the cold mountains)
         return t > 0.66F ? RED : t > 0.47F ? BLOSSOM : NONE;
      }
      return part == 4 && t > 0.45F ? ASHEN : NONE;
   }

   /** The parts of a mood's land: the wood it is named for, open land in it, and a grove of another kind. */
   public static final int WOOD = 0, OPEN = 1, GROVE = 2;
   /** How many zones may be a mood's, of all (one in five of these is not). */
   private static final float RARE = 0.36F;

   /**
    * Which part a place lies in. Open land and groves are a few hundred blocks across at most, with ragged edges, and have
    * a strip of the wood between them.
    */
   public static int part(Zone zone, float x, float z) {
      float n = 0.8F * noise(x / 330.0F, z / 330.0F, zone.salt + 210) + 0.5F * noise(x / 135.0F, z / 135.0F, zone.salt + 213) + 0.2F * noise(x / 46.0F, z / 46.0F, zone.salt + 211) + 0.1F * noise(x / 13.0F, z / 13.0F, zone.salt + 212);
      // (the elder wood is mostly glade: its own wood and its groves are smaller)
      boolean elder = zone.kind == ELDER, marsh = zone.kind == GLOWCAP;
      return n > (elder ? -0.06F : marsh ? 0.0F : 0.17F) ? OPEN : n < (elder ? -0.30F : marsh ? -0.26F : -0.19F) ? GROVE : WOOD;
   }

   /** Whether the climate is known, and with it which zone has which theme. */
   public boolean known() {
      return !Float.isNaN(this.warmth.at(0, 0));
   }

   /** Whether a place has its zone's own ground and biomes, not the border mountains'. */
   public static boolean inside(Cell cell, float x, float z) {
      return edge(cell, x, z) > 0.0F;
   }

   /** How far (in zoneInner) a place lies inside its zone's own ground: below 0 outside it, on the ragged line 0. */
   public static float edge(Cell cell, float x, float z) {
      return cell.zoneInner - (0.45F + 0.22F * noise(x / 37.0F, z / 37.0F, 303) + 0.1F * noise(x / 9.0F, z / 9.0F, 304));
   }

   /** How wide (in zoneInner) the fringe round a mood's ground is, and the open band just inside it. */
   public static final float FRINGE = 0.28F, OPENING = 0.14F;

   public Zone zone(Cell cell) {
      return cell.zoneInner <= 0.0F ? PLAIN : this.zone(cell.terrainRegionCenterX, cell.terrainRegionCenterZ);
   }

   /** A place's cell with nothing in it but its zone. */
   public Cell look(float x, float z) {
      Cell cell = CELL.get();
      cell.reset();
      this.zones.apply(cell, x, z);
      return cell;
   }

   /** How far (0 to 1) erosion and the filters keep their hands off a place: cliffs and terraces stay sharp. */
   public float hold(Cell cell) {
      int kind = this.zone(cell).kind;
      // (woods are left to the weather more than terraces and cliffs; the marsh not at all: a tenth of what the filters take was all its height over the water)
      return kind == NONE ? 0.0F : (kind == GLOOM || kind == ELDER ? 0.45F : kind == GLOWCAP ? 1.0F : 0.9F) * smooth(cell.zoneInner / 0.6F);
   }

   /** Gives a cell holding the land without rivers the land of its theme. False: it has none. */
   public boolean apply(Cell cell, float x, float z) {
      Zone zone = this.zone(cell);
      if (zone.kind == NONE) {
         return false;
      }
      float h = cell.height / this.unit - this.sea;
      // the shore keeps its place
      float w = smooth(cell.zoneInner) * smooth((h - 1.0F) / 9.0F);
      if (w <= 0.0F) {
         return false;
      }
      cell.height = (this.sea + h + w * (Math.max(zone.kind == GLOWCAP ? -4.0F : 5.0F, this.land(zone, x, z)) - h)) * this.unit;
      return true;
   }

   /** The theme's land: blocks above the sea. */
   public float land(Zone zone, float x, float z) {
      return switch (zone.kind) {
         case BLOSSOM -> this.terraces(zone, x, z);
         case ASHEN -> this.volcano(zone, x, z);
         case GLOOM -> this.gloom(zone, x, z);
         case ELDER -> this.elder(zone, x, z);
         case GOLD -> this.scarps(zone, x, z);
         case GLOWCAP -> this.marsh(zone, x, z);
         default -> this.mesas(zone, x, z);
      };
   }

   // ---------------------------------------------------------------------------------------------- the four moods

   /** How wide the bare hill in the gloomy wood is, from its middle out, and how high. */
   public static final float KNOLL = 230.0F, KNOLL_HIGH = 64.0F;

   /** Low dark hills, long backs and hollows between them, and one bare hill over it all. */
   private float gloom(Zone zone, float x, float z) {
      float wx = x + 45.0F * noise(x / 210.0F, z / 210.0F, zone.salt + 80), wz = z + 45.0F * noise(x / 210.0F, z / 210.0F, zone.salt + 81);
      float v = 22.0F + 18.0F * noise(wx / 430.0F, wz / 430.0F, zone.salt + 82) + 8.0F * noise(wx / 160.0F, wz / 160.0F, zone.salt + 83) + 2.5F * noise(x / 52.0F, z / 52.0F, zone.salt + 84);
      float back = 1.0F - 2.0F * Math.abs(noise(wx / 340.0F, wz / 340.0F, zone.salt + 85));
      v += 17.0F * smooth((back - 0.45F) / 0.5F);
      double a = Math.atan2(z - zone.z, x - zone.x);
      float out = this.far(zone, x, z) * (1.0F + 0.16F * noise((float)Math.cos(a) * 1.8F + 3.0F, (float)Math.sin(a) * 1.8F, zone.salt + 86)), up = 1.0F - out / KNOLL;
      if (up > 0.0F) {
         // steep under its flat top, with a long foot
         float hill = 0.35F * smooth(up / 0.9F) + 0.65F * smooth((up - 0.22F) / 0.55F);
         v = v * (1.0F - 0.75F * smooth(up / 0.5F)) + 12.0F * smooth(up / 0.5F) + KNOLL_HIGH * hill + 2.5F * noise(x / 24.0F, z / 24.0F, zone.salt + 87) * (1.0F - smooth((up - 0.8F) / 0.1F));
      }
      return v;
   }

   /** Broad vales under great trees, and a low mound in the middle for the greatest of them. */
   private float elder(Zone zone, float x, float z) {
      float wx = x + 60.0F * noise(x / 320.0F, z / 320.0F, zone.salt + 90), wz = z + 60.0F * noise(x / 320.0F, z / 320.0F, zone.salt + 91);
      float v = 36.0F + 52.0F * noise(wx / 620.0F, wz / 620.0F, zone.salt + 92) + 24.0F * noise(wx / 240.0F, wz / 240.0F, zone.salt + 93) + 3.0F * noise(x / 70.0F, z / 70.0F, zone.salt + 94);
      float up = 1.0F - this.far(zone, x, z) / 300.0F;
      return up > 0.0F ? v + (46.0F - v) * smooth(up / 0.7F) + 3.0F * noise(x / 40.0F, z / 40.0F, zone.salt + 95) * smooth(up / 0.3F) : v;
   }

   /** How far above (over 0) or below a cliff of the golden vale a place lies, in hundreds of blocks about: the lower of them first. */
   public float scarp(Zone zone, float x, float z, int which) {
      float wx = x + 55.0F * noise(x / 170.0F, z / 170.0F, zone.salt + 100) + 17.0F * noise(x / 55.0F, z / 55.0F, zone.salt + 101), wz = z + 55.0F * noise(x / 170.0F, z / 170.0F, zone.salt + 102) + 17.0F * noise(x / 55.0F, z / 55.0F, zone.salt + 103);
      float g = 0.8F * noise(wx / 760.0F, wz / 760.0F, zone.salt + 104) + 0.22F * noise(wx / 250.0F, wz / 250.0F, zone.salt + 105);
      return g + 0.007F * noise(x / 17.0F, z / 17.0F, zone.salt + 106) + 0.003F * noise(x / 7.0F, z / 7.0F, zone.salt + 107) - (which == 0 ? -0.02F : 0.2F);
   }

   /** Two long winding cliffs of red rock with wooded benches above and below them, and needles of rock left standing at their feet. */
   private float scarps(Zone zone, float x, float z) {
      float low = this.scarp(zone, x, z, 0), high = this.scarp(zone, x, z, 1);
      float v = 17.0F + 7.0F * noise(x / 260.0F, z / 260.0F, zone.salt + 108) + 3.0F * noise(x / 80.0F, z / 80.0F, zone.salt + 109);
      float first = 46.0F + 10.0F * noise(x / 300.0F, z / 300.0F, zone.salt + 110), second = 58.0F + 14.0F * noise(x / 340.0F, z / 340.0F, zone.salt + 111);
      // fallen rock and soil at the foot, the sheer face over it, and the bench leaning back
      v += first * (0.26F * smooth((low + 0.07F) / 0.07F) + 0.62F * smooth(low / 0.018F) + 0.12F * smooth((low - 0.01F) / 0.14F));
      v += second * (0.26F * smooth((high + 0.07F) / 0.07F) + 0.62F * smooth(high / 0.018F) + 0.12F * smooth((high - 0.01F) / 0.14F));
      float foot = smooth((low + 0.16F) / 0.05F) * smooth((-0.015F - low) / 0.02F);
      if (foot > 0.0F) {
         float cx = x / 92.0F, cz = z / 92.0F, most = 0.0F;
         for (int k = 0; k < 4; k++) {
            int i = (int)Math.floor(cx - 0.5F) + (k & 1), j = (int)Math.floor(cz - 0.5F) + (k >> 1), salt = zone.salt + 112;
            if (hash(i, j, salt) > 0.5F) {
               continue;
            }
            float dx = x - (i + 0.2F + 0.6F * hash(i, j, salt + 1)) * 92.0F, dz = z - (j + 0.2F + 0.6F * hash(i, j, salt + 2)) * 92.0F, round = 4.5F + 6.5F * hash(i, j, salt + 3), tall = 22.0F + 34.0F * hash(i, j, salt + 4);
            float a = (float)Math.atan2(dz, dx), d = (float)Math.sqrt(dx * dx + dz * dz), edge = round * (1.0F + 0.25F * noise((float)Math.cos(a) * 1.6F + i, (float)Math.sin(a) * 1.6F + j, salt + 5));
            float beds = 0.0F;
            for (int bed = 0; bed < 4; bed++) {
               beds += 0.25F * tall * smooth((edge * (1.0F - 0.16F * bed) - d) / 1.6F);
            }
            most = Math.max(most, Math.max(beds, 0.22F * tall * smooth(1.0F - (d - edge) / 11.0F)));
         }
         v += most * foot;
      }
      return v;
   }

   /** Flat wet land a little over the water, with pools all through it, and low round rises. */
   private float marsh(Zone zone, float x, float z) {
      float wx = x + 22.0F * noise(x / 80.0F, z / 80.0F, zone.salt + 120), wz = z + 22.0F * noise(x / 80.0F, z / 80.0F, zone.salt + 121);
      float v = 4.2F + 3.0F * noise(x / 140.0F, z / 140.0F, zone.salt + 122) + 1.3F * noise(x / 38.0F, z / 38.0F, zone.salt + 123);
      float pool = noise(wx / 125.0F, wz / 125.0F, zone.salt + 124) + 0.35F * noise(wx / 46.0F, wz / 46.0F, zone.salt + 125) + 0.12F * noise(x / 15.0F, z / 15.0F, zone.salt + 126);
      float cx = x / 230.0F, cz = z / 230.0F;
      for (int k = 0; k < 4; k++) {
         int i = (int)Math.floor(cx - 0.5F) + (k & 1), j = (int)Math.floor(cz - 0.5F) + (k >> 1);
         if (hash(i, j, zone.salt + 127) < 0.55F) {
            float d = (float)Math.hypot(cx - i - 0.25F - 0.5F * hash(i, j, zone.salt + 128), cz - j - 0.25F - 0.5F * hash(i, j, zone.salt + 129)) * 230.0F, up = 1.0F - d / (38.0F + 34.0F * hash(i, j, zone.salt + 130));
            v += up > 0.0F ? (7.0F + 11.0F * hash(i, j, zone.salt + 131)) * smooth(up) : 0.0F;
            pool -= up > 0.0F ? 0.8F * smooth(up / 0.3F) : 0.0F;
         }
      }
      // (an island for the greatest of the mushrooms, in a lake of its own)
      float far = this.far(zone, x, z), bent = 34.0F * noise(x / 95.0F, z / 95.0F, zone.salt + 134) + 13.0F * noise(x / 33.0F, z / 33.0F, zone.salt + 132);
      far += bent * smooth((far - 40.0F) / 60.0F);
      pool = pool * smooth((far - 132.0F) / 40.0F) + 0.5F * smooth((126.0F - far) / 24.0F) * smooth((far - 44.0F) / 14.0F) - 0.6F * (1.0F - smooth((far - 34.0F) / 14.0F));
      if (far < 50.0F) {
         v = v + (6.0F - v) * smooth((50.0F - far) / 16.0F);
      }
      return v + (-2.1F + 1.3F * noise(x / 30.0F, z / 30.0F, zone.salt + 133) - v) * smooth((pool - 0.15F) / 0.11F);
   }

   // ---------------------------------------------------------------------------------------------- blossom terraces

   private static final int STEPS = 7;

   /** Where on the stair of terraces a place lies, 0 (its foot) to STEPS. */
   public float stair(Zone zone, float x, float z) {
      float dx = x - zone.x, dz = z - zone.z, far = (float)Math.sqrt(dx * dx + dz * dz);
      float wx = x + 70.0F * noise(x / 310.0F, z / 310.0F, zone.salt + 1), wz = z + 70.0F * noise(x / 310.0F, z / 310.0F, zone.salt + 2);
      float n = 0.62F * noise(wx / 520.0F, wz / 520.0F, zone.salt + 3) + 0.27F * noise(wx / 210.0F, wz / 210.0F, zone.salt + 4) + 0.11F * noise(wx / 90.0F, wz / 90.0F, zone.salt + 5);
      // the whole zone climbs towards its middle
      float f = 0.13F + 0.50F * n + 0.80F * (1.0F - smooth(far / (0.47F * this.size)));
      // scalloped edges
      f += 0.010F * noise(x / 31.0F, z / 31.0F, zone.salt + 6) + 0.006F * noise(x / 11.0F, z / 11.0F, zone.salt + 7);
      return Math.max(0.0F, Math.min(0.999F, f)) * STEPS;
   }

   private float terraces(Zone zone, float x, float z) {
      float at = this.stair(zone, x, z);
      int step = (int)at;
      float part = at - step, v = 12.0F;
      for (int k = 0; k < step; k++) {
         v += rise(zone, k);
      }
      // a sheer face at the foot of each step, and a top that leans back a little
      // (a steep face of rock with a slope of fallen rock at its foot, not a sheer wall)
      float face = 0.75F * smooth((part - 0.86F) / 0.1F) + 0.25F * smooth((part - 0.7F) / 0.3F);
      v += face * (rise(zone, step) - 4.0F) + 4.0F * part;
      return v + 1.4F * noise(x / 43.0F, z / 43.0F, zone.salt + 8) * (1.0F - face);
   }

   private static float rise(Zone zone, int step) {
      // (higher towards the top)
      return 10.0F + 1.8F * step + 12.0F * hash(step, 3, zone.salt + 9);
   }

   // ---------------------------------------------------------------------------------------------- the ashen peak

   /** How far out the mountain reaches. */
   public float foot(Zone zone) {
      return Math.min(980.0F, 1.02F * zone.room);
   }

   public float peak(Zone zone) {
      return 430.0F + 70.0F * hash(1, 1, zone.salt + 20);
   }

   public float rim(Zone zone) {
      return 74.0F + 22.0F * hash(2, 1, zone.salt + 20);
   }

   /** The lava's height in the crater (blocks above the sea). */
   public float lake(Zone zone) {
      return this.peak(zone) - 46.0F;
   }

   public float far(Zone zone, float x, float z) {
      return (float)Math.hypot(x - zone.x, z - zone.z);
   }

   private float volcano(Zone zone, float x, float z) {
      float r = this.far(zone, x, z), foot = this.foot(zone), peak = this.peak(zone), rim = this.rim(zone);
      float plain = 14.0F + 5.0F * noise(x / 240.0F, z / 240.0F, zone.salt + 21) + 2.0F * noise(x / 60.0F, z / 60.0F, zone.salt + 22);
      // small cones on the plain round it
      float cx = x / 290.0F, cz = z / 290.0F;
      for (int k = 0; k < 4; k++) {
         int i = (int)Math.floor(cx - 0.5F) + (k & 1), j = (int)Math.floor(cz - 0.5F) + (k >> 1);
         if (hash(i, j, zone.salt + 23) > 0.45F) {
            continue;
         }
         float d = (float)Math.hypot(cx - i - 0.25F - 0.5F * hash(i, j, zone.salt + 24), cz - j - 0.25F - 0.5F * hash(i, j, zone.salt + 25)) * 290.0F;
         float high = 16.0F + 26.0F * hash(i, j, zone.salt + 26), wide = 2.1F * high;
         if (d < wide) {
            float up = 1.0F - d / wide;
            plain += high * Math.min(up * (0.5F + 0.6F * up), 0.83F - 1.5F * Math.max(0.0F, up - 0.86F));
         }
      }
      // not a perfect circle, and ribs run down it
      double a = Math.atan2(z - zone.z, x - zone.x);
      float ca = (float)Math.cos(a), sa = (float)Math.sin(a);
      r *= 1.0F + 0.13F * noise(ca * 1.7F + 9.0F, sa * 1.7F - 4.0F, zone.salt + 27) + 0.02F * noise(x / 60.0F, z / 60.0F, zone.salt + 28);
      float up = 1.0F - r / foot;
      if (up <= 0.0F) {
         return plain;
      }
      float top = 1.0F - rim / foot;
      float body = peak * (float)Math.pow(Math.min(up, top) / top, 2.2);
      float rib = 1.0F - 2.0F * Math.abs(noise(ca * 5.2F + r / 420.0F, sa * 5.2F - r / 500.0F, zone.salt + 29));
      float fine = 1.0F - 2.0F * Math.abs(noise(ca * 14.0F + r / 130.0F, sa * 14.0F, zone.salt + 30));
      float groove = this.stream(zone, x, z);
      // (it has filled the furrows beside it)
      float much = smooth(up / 0.25F) * smooth((r - rim) / 90.0F) * (1.0F - 0.9F * smooth((groove + 3.0F) / 2.5F));
      body += much * (0.075F * body + 5.0F) * (rib + 0.45F * fine - 0.55F);
      if (r < rim) {
         // the crater: broken edge, sheer inside, its floor under the lava
         float in = 1.0F - r / rim;
         body += 7.0F * noise(ca * 4.0F, sa * 4.0F, zone.salt + 31) * (1.0F - smooth(in / 0.2F)) - 62.0F * smooth((in - 0.03F) / 0.2F);
      }
      float v = Math.max(plain, plain * (1.0F - smooth(up / 0.3F)) + body);
      return groove > 0.0F ? v - 3.0F * smooth(groove / 0.35F) : v;
   }

   /** The streams of lava down its sides: above 0 in one (1 in its middle), below 0 beside them (in halves of their width). */
   public float stream(Zone zone, float x, float z) {
      float r = this.far(zone, x, z), foot = this.foot(zone), rim = this.rim(zone);
      if (r < rim * 1.12F || r > 0.95F * foot) {
         return -9.0F;
      }
      double a = Math.atan2(z - zone.z, x - zone.x);
      int count = 4 + (int)(3.0F * hash(3, 1, zone.salt + 40));
      float best = -9.0F;
      for (int k = 0; k < count; k++) {
         float end = (0.42F + 0.48F * hash(k, 2, zone.salt + 41)) * foot;
         if (r > end) {
            continue;
         }
         double at = (k + 0.15 + 0.7 * hash(k, 3, zone.salt + 42)) / count * Math.PI * 2.0;
         // it finds its way down in bends
         at += (34.0F * noise(r / 95.0F, k * 5.3F, zone.salt + 43) + 9.0F * noise(r / 27.0F, k * 3.1F, zone.salt + 44)) * smooth((r - rim) / 120.0F) / r;
         float off = (float)Math.abs(Math.IEEEremainder(a - at, Math.PI * 2.0)) * r;
         float half = 2.6F + 2.2F * smooth((r - rim) / (end - rim)) + 5.0F * smooth((r - end + 16.0F) / 10.0F) * smooth((end - r) / 5.0F);
         best = Math.max(best, 1.0F - off / half);
      }
      return best;
   }

   // ---------------------------------------------------------------------------------------------- the red wastes

   /** 0 in the country of mesas, 1 among the dunes. */
   public float dunes(Zone zone, float x, float z) {
      float n = noise(x / 820.0F, z / 820.0F, zone.salt + 60) + 0.25F * noise(x / 260.0F, z / 260.0F, zone.salt + 61);
      return smooth((n + 0.02F) / 0.16F);
   }

   private float mesas(Zone zone, float x, float z) {
      float sand = this.dunes(zone, x, z), v = 0.0F;
      if (sand < 1.0F) {
         float wx = x + 38.0F * noise(x / 140.0F, z / 140.0F, zone.salt + 62), wz = z + 38.0F * noise(x / 140.0F, z / 140.0F, zone.salt + 63);
         float g = 0.66F * noise(wx / 330.0F, wz / 330.0F, zone.salt + 64) + 0.26F * noise(wx / 130.0F, wz / 130.0F, zone.salt + 65);
         g += 0.018F * noise(x / 19.0F, z / 19.0F, zone.salt + 66) + 0.010F * noise(x / 8.0F, z / 8.0F, zone.salt + 67);
         float land = 13.0F + 5.0F * noise(x / 120.0F, z / 120.0F, zone.salt + 68);
         // three beds of hard rock, each a cliff with rubble at its foot
         for (int k = 0; k < 3; k++) {
            float from = 0.06F + 0.085F * k, high = 24.0F + 15.0F * hash(k, 5, zone.salt + 69);
            land += 0.24F * high * smooth((g - from + 0.05F) / 0.05F) + 0.76F * high * smooth((g - from) / 0.016F);
         }
         // spires out in the open: slender needles, hoodoos with ledges, flat-topped buttes; and small spikes about them
         float spire = 0.0F;
         for (int size = 0; size < 2; size++) {
            float cell = size == 0 ? 175.0F : 58.0F, cx = x / cell, cz = z / cell;
            for (int k = 0; k < 4; k++) {
               int i = (int)Math.floor(cx - 0.5F) + (k & 1), j = (int)Math.floor(cz - 0.5F) + (k >> 1), salt = zone.salt + 70 + 40 * size;
               if (hash(i, j, salt) > (size == 0 ? 0.55F : 0.3F)) {
                  continue;
               }
               float px = (i + 0.2F + 0.6F * hash(i, j, salt + 1)) * cell, pz = (j + 0.2F + 0.6F * hash(i, j, salt + 2)) * cell;
               float kind = size == 1 ? 0.0F : hash(i, j, salt + 3), r1 = hash(i, j, salt + 4), r2 = hash(i, j, salt + 5);
               // as in the Grand Canyon: beds of hard rock, each a sheer cliff, each set back a little from the one below, a flat cap
               float round, high, shrink;
               if (kind < 0.42F) {
                  round = size == 1 ? 3.0F + 3.0F * r1 : 5.0F + 5.0F * r1;
                  high = size == 1 ? 12.0F + 16.0F * r2 : 36.0F + 40.0F * r2;
                  shrink = 0.55F;
               } else if (kind < 0.8F) {
                  round = 9.0F + 9.0F * r1;
                  high = 40.0F + 45.0F * r2;
                  shrink = 0.3F;
               } else {
                  round = 16.0F + 16.0F * r1;
                  high = 30.0F + 30.0F * r2;
                  shrink = 0.12F;
               }
               float dx = x - px, dz = z - pz;
               if (Math.abs(dx) > round + 32.0F || Math.abs(dz) > round + 32.0F) {
                  continue;
               }
               // an outline of its own, smooth: broken in and out by the joints of the rock, not block by block
               float a2 = (float)Math.atan2(dz, dx);
               float edge = round * (1.0F + 0.2F * noise((float)Math.cos(a2) * 1.6F + i * 3.1F, (float)Math.sin(a2) * 1.6F + j * 2.3F, salt + 6)
                  + 0.08F * noise((float)Math.cos(a2) * 4.5F + i, (float)Math.sin(a2) * 4.5F + j, salt + 7));
               float d = (float)Math.sqrt(dx * dx + dz * dz), hh = 0.0F, base = 0.0F;
               int beds = 3 + (int)(3.0F * hash(i, j, salt + 8));
               for (int bed = 0; bed < beds; bed++) {
                  float thick = high / beds * (0.7F + 0.6F * hash(bed, i * 31 + j, salt + 9));
                  float at = edge * (1.0F - shrink * bed / beds);
                  // each bed a sheer cliff, with a narrow ledge on top where the one above is set back
                  hh += thick * smooth((at - d) / 1.3F);
                  base += thick;
               }
               // fallen rock in a slope round its foot
               hh = Math.max(hh, 0.24F * base * smooth(1.0F - (d - edge) / (8.0F + 0.5F * round)) * (0.8F + 0.4F * noise(x / 11.0F, z / 11.0F, salt + 11)));
               spire = Math.max(spire, hh);
            }
         }
         land = Math.max(land, 13.0F + spire);
         v += (1.0F - sand) * land;
      }
      if (sand > 0.0F) {
         // long ridges across the wind, gentle on one side and steep on the other
         float along = (0.83F * x + 0.56F * z + 46.0F * noise(x / 170.0F, z / 170.0F, zone.salt + 77)) / 92.0F;
         float f = along - (float)Math.floor(along), ridge = f < 0.74F ? f / 0.74F : (1.0F - f) / 0.26F;
         float high = 13.0F * (0.45F + 0.8F * (0.5F + noise(x / 210.0F, z / 210.0F, zone.salt + 78)));
         v += sand * (14.0F + 9.0F * noise(x / 420.0F, z / 420.0F, zone.salt + 79) + high * ridge * ridge * (3.0F - 2.0F * ridge));
      }
      return v;
   }

   /** Squares this wide hold one arch of rock at most. */
   private static final float ARCHES = 380.0F;
   /** How far from its middle an arch reaches. */
   private static final float SPAN = 52.0F;

   // ---------------------------------------------------------------------------------------------- odds and ends

   /** Smooth noise, about -0.7 to 0.7. */
   public static float noise(float x, float z, int seed) {
      // (turned, or the grid shows)
      float u = 0.7986F * x + 0.6018F * z + (seed & 255) * 1.37F, v = 0.7986F * z - 0.6018F * x - (seed >> 8 & 255) * 1.91F;
      int ix = (int)Math.floor(u), iz = (int)Math.floor(v);
      float fx = u - ix, fz = v - iz;
      float wx = fx * fx * fx * (fx * (fx * 6.0F - 15.0F) + 10.0F), wz = fz * fz * fz * (fz * (fz * 6.0F - 15.0F) + 10.0F);
      float a = slope(ix, iz, fx, fz, seed), b = slope(ix + 1, iz, fx - 1.0F, fz, seed);
      float c = slope(ix, iz + 1, fx, fz - 1.0F, seed), d = slope(ix + 1, iz + 1, fx - 1.0F, fz - 1.0F, seed);
      return a + (b - a) * wx + (c + (d - c) * wx - a - (b - a) * wx) * wz;
   }

   private static final float[] TURN = new float[512];

   static {
      for (int i = 0; i < 256; i++) {
         TURN[i * 2] = (float)Math.cos(i * Math.PI / 128.0);
         TURN[i * 2 + 1] = (float)Math.sin(i * Math.PI / 128.0);
      }
   }

   private static float slope(int x, int z, float dx, float dz, int seed) {
      int i = (int)(hash(x, z, seed) * 256.0F) & 255;
      return TURN[i * 2] * dx + TURN[i * 2 + 1] * dz;
   }

   public static float hash(int x, int z, int seed) {
      int h = x * 374761393 + z * 668265263 + seed * 1274126177;
      h = (h ^ h >>> 13) * 1274126177;
      h ^= h >>> 16;
      return (h & 0xFFFFFF) / (float)0x1000000;
   }

   public static float smooth(float v) {
      v = Math.max(0.0F, Math.min(1.0F, v));
      return v * v * (3.0F - 2.0F * v);
   }
}
