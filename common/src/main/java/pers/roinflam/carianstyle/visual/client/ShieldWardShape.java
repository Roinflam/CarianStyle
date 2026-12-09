package pers.roinflam.carianstyle.visual.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import pers.roinflam.carianstyle.platform.Services;

// BEWLR 的 getQuads() 是空的，给 renderByItem 传只记录不绘制的 CaptureBuffer 画一遍；PoseStack 用单位矩阵，收到的就是最终坐标。
// 假画布要按渲染类型各发一个 Recorder：附魔物品走 VertexMultiConsumer.create(光效, 本体)，两个参数是同一对象会抛 Duplicate delegates。
// renderByItem 是别人的代码，整段 try/catch，出任何异常都退回包围盒。
// 2D 精灵物品的轮廓在贴图 alpha 里，靠 ItemModelGenerator 生成的侧壁描出；侧壁投影面积为零，只能沿边做 DDA 标记。
public final class ShieldWardShape {

    // 不用 System.out：正式客户端不会把它收进 latest.log
    private static final Logger LOGGER = LogUtils.getLogger();

    private static final boolean DEBUG = false;

    // 中间 16 格对齐原版物品贴图的分辨率，轮廓像素级贴合；四周各多一格见 INNER
    private static final int RES = 18;

    // 四周这一格空白不能省：灌水要从确定在外部的格子起步。
    // 形状贴着边界时只要有一格因取整没标成墙，水就会从缺口灌进去，把实心的挡板整块当成外部。
    private static final int INNER = RES - 2;

    // 5 档在盾牌这个尺寸上已经看不出台阶，再多矩形就碎了
    private static final int ALPHA_BANDS = 5;

    public static final int RECT_STRIDE = 8;
    public static final int EDGE_STRIDE = 6;
    public static final int ANCHOR_STRIDE = 2;

    private static final int MAX_ANCHORS = 8;
    private static final int ANCHOR_MIN_DIST = 2;

    // 只是兜底，防止异常模型撑出大盒子；厚度正常由 resolveBackZ 从几何里量
    private static final float MAX_SHELL_DEPTH = 2f / 16f;

    // 1/16 是原版挡板的厚度，再薄侧缘就看不见了
    private static final float MIN_SHELL_DEPTH = 1f / 16f;

    // 比半个像素小，只滤浮点误差
    private static final float PLANE_EPSILON = 1f / 64f;

    private static final float EPSILON = 1.0e-4f;

    private static final int DDA_SUBSTEPS = 4;

    // 资源包重载后全是新的模型实例，旧条目不会再命中，超限直接清空
    private static final int MAX_CACHE = 64;

    private static final RandomSource RANDOM = RandomSource.create();

    private static final int DUMMY_LIGHT = 0x00F000F0;

    // 按模型身份做键：举盾时 override 会切到另一个 BakedModel，两种轮廓自然分开。只在渲染线程用。
    private static final Map<BakedModel, Baked> CACHE = new IdentityHashMap<>();

    private ShieldWardShape() {
    }

    // 原点在物品几何中心，1 单位 = 1 格，+Z 为正面，和 ShieldWardRenderer 的绘制空间一致
    public static final class Baked {

        public final float halfWidth;
        public final float halfHeight;
        public final float centerX;
        public final float centerY;
        public final float frontZ;
        public final float backZ;

        // 每条 x0, y0, x1, y1, e00, e10, e11, e01；后四个是四角的边缘系数，0 最靠内、1 贴着轮廓
        public final float[] faceRects;

        // 每条 x0, y0, x1, y1, nx, ny；(nx, ny) 是朝轮廓外的单位法线
        public final float[] edges;

        public final float[] boxEdges;

        public final float[] sparkAnchors;

        // 原版 renderByItem 画盾前会 scale(1, -1, -1)，截 BEWLR 拿到的外侧在 +Z，读 quad 的外侧在 -Z；画错边膜会跑到盾牌内侧被挡住。
        // 模组的 BEWLR 没照抄那句 scale 时膜也会在内侧，外部判断不了，遇到再单独处理。
        public final boolean filmOnFront;

        public final boolean fallback;

        private Baked(float halfWidth, float halfHeight, float centerX, float centerY,
                      float frontZ, float backZ,
                      float[] faceRects, float[] edges, float[] boxEdges,
                      float[] sparkAnchors, boolean filmOnFront, boolean fallback) {
            this.halfWidth = halfWidth;
            this.halfHeight = halfHeight;
            this.centerX = centerX;
            this.centerY = centerY;
            this.frontZ = frontZ;
            this.backZ = backZ;
            this.faceRects = faceRects;
            this.edges = edges;
            this.boxEdges = boxEdges;
            this.sparkAnchors = sparkAnchors;
            this.filmOnFront = filmOnFront;
            this.fallback = fallback;
        }

        public int rectCount() {
            return faceRects.length / RECT_STRIDE;
        }

        public int edgeCount() {
            return edges.length / EDGE_STRIDE;
        }

        public int anchorCount() {
            return sparkAnchors.length / ANCHOR_STRIDE;
        }
    }

    // 任何环节失败都退回包围盒结果，不返回 null
    public static Baked of(BakedModel model, ItemStack stack, ItemDisplayContext displayContext) {
        Baked cached = CACHE.get(model);
        if (cached != null) {
            return cached;
        }
        Baked baked;
        try {
            baked = bake(model, stack, displayContext);
            if (baked == null && DEBUG) {
                LOGGER.info("[CarianStyle/WardShape] " + stack.getDescriptionId()
                        + " 烘焙返回空 → 用兜底方盒（原版盾尺寸）"
                        + " 路径=" + (model.isCustomRenderer() ? "截取BEWLR" : "读模型quad"));
            }
        } catch (Throwable t) {
            // 截取 BEWLR 等于在跑别人的代码，任何意外都不能让特效弄崩渲染
            if (DEBUG) {
                LOGGER.info("[CarianStyle/WardShape] " + stack.getDescriptionId()
                        + " 烘焙抛异常 → 用兜底方盒（原版盾尺寸）: " + t);
                LOGGER.error("[CarianStyle/WardShape] 烘焙异常堆栈", t);
            }
            baked = degenerate();
        }
        if (baked == null) {
            baked = degenerate();
        }
        if (CACHE.size() >= MAX_CACHE) {
            CACHE.clear();
        }
        CACHE.put(model, baked);
        return baked;
    }

    public static void clearCache() {
        CACHE.clear();
    }

    @Nullable
    private static Baked bake(BakedModel model, ItemStack stack, ItemDisplayContext displayContext) {
        TriSoup soup = model.isCustomRenderer()
                ? captureFromBewlr(stack, displayContext)
                : collectFromQuads(model);
        if (soup == null || soup.count == 0) {
            return null;
        }

        float minX = soup.minX, maxX = soup.maxX;
        float minY = soup.minY, maxY = soup.maxY;
        float spanX = maxX - minX;
        float spanY = maxY - minY;
        if (spanX < EPSILON || spanY < EPSILON) {
            return null;
        }

        float frontZ = soup.maxZ;
        float backZ = resolveBackZ(soup, frontZ);

        boolean[] footprint = new boolean[RES * RES];
        // 墙记在格与格之间的缝上：竖缝 (RES+1) 列 × RES 行，横缝 RES 列 × (RES+1) 行
        boolean[] vWall = new boolean[(RES + 1) * RES];
        boolean[] hWall = new boolean[RES * (RES + 1)];
        rasterize(soup, minX, minY, spanX, spanY, footprint, vWall, hWall);

        boolean[] mask = solveSilhouette(footprint, vWall, hWall);
        if (mask == null) {
            return null;
        }

        int[] dist = distanceField(mask);
        int maxDist = 1;
        for (int d : dist) {
            if (d > maxDist) {
                maxDist = d;
            }
        }

        // 格点（而非格心）上的边缘系数：相邻格取平均，使相邻矩形共享的角值连续
        float[] cornerEdge = cornerEdgeField(mask, dist, maxDist);

        float centerX = (minX + maxX) * 0.5f;
        float centerY = (minY + maxY) * 0.5f;
        float cellW = spanX / INNER;
        float cellH = spanY / INNER;
        // 栅格 0 号格在形状左下角再往外一格，原点跟着外移一格
        float originX = minX - centerX - cellW;
        float originY = minY - centerY - cellH;
        float[] faceRects = greedyMesh(mask, dist, maxDist, cornerEdge,
                originX, originY, cellW, cellH);

        float[] edges = traceOutline(mask, originX, originY, cellW, cellH);
        if (edges.length == 0) {
            return null;
        }

        float[] anchors = pickAnchors(mask, dist, originX, originY, cellW, cellH);

        float halfW = spanX * 0.5f;
        float halfH = spanY * 0.5f;
        float[] boxEdges = boxEdges(halfW, halfH);

        if (DEBUG) {
            int filled = 0;
            for (boolean b : mask) {
                if (b) {
                    filled++;
                }
            }
            LOGGER.info("[CarianStyle/WardShape] " + stack.getDescriptionId()
                    + " 路径=" + (model.isCustomRenderer() ? "截取BEWLR" : "读模型quad")
                    + " 三角形=" + soup.count
                    + " 包围盒 x[" + fmt(minX) + "," + fmt(maxX) + "]"
                    + " y[" + fmt(minY) + "," + fmt(maxY) + "]"
                    + " z[" + fmt(soup.minZ) + "," + fmt(soup.maxZ) + "]"
                    + " 中心=(" + fmt(centerX) + "," + fmt(centerY) + ")"
                    + " 半宽高=(" + fmt(halfW) + "," + fmt(halfH) + ")"
                    + " 正背Z=(" + fmt(frontZ) + "," + fmt(backZ) + ")"
                    + " 轮廓格数=" + filled + "/" + (RES * RES)
                    + " 面片=" + (faceRects.length / RECT_STRIDE)
                    + " 边段=" + (edges.length / EDGE_STRIDE));
        }

        // BEWLR 截来的坐标已含原版那句 scale(1,-1,-1)，外侧在 +Z；读 quad 那条路没有，外侧在 -Z
        boolean filmOnFront = model.isCustomRenderer();

        return new Baked(halfW, halfH, centerX, centerY, frontZ, backZ,
                faceRects, edges, boxEdges, anchors, filmOnFront, false);
    }

    private static String fmt(float v) {
        return String.format("%.3f", v);
    }

    // 坐标按截 BEWLR 那套基准，JSON 模型走到这里 Z 会偏半格；那时连包围盒都没量出来，不值得再分一套。
    // 尺寸取自原版 ShieldModel 挡板 addBox(-6, -11, -2, 12, 22, 1)，除以 16 并计入 BEWLR 的 scale(1, -1, -1)。
    private static Baked degenerate() {
        float halfW = 6f / 16f;
        float halfH = 11f / 16f;
        float[] rect = {
                -halfW, -halfH, halfW, halfH,
                1f, 1f, 1f, 1f
        };
        float[] edges = boxEdges(halfW, halfH);
        float[] anchors = {
                -halfW * 0.4f, halfH * 0.35f,
                halfW * 0.42f, -halfH * 0.2f,
                0f, halfH * 0.6f
        };
        return new Baked(halfW, halfH, 0f, 0f, 2f / 16f, 1f / 16f,
                rect, edges, edges, anchors, true, true);
    }

    // 不能直接用包围盒最小 Z：原版手柄向后伸到 z = -0.313，挡板只占 0.063~0.125，算出来是挡板厚度的七倍。
    // 取比正面低、离正面最近的那层朝 Z 的面；带浮雕盾心的会取到盾心底面，偏薄总比偏厚好。
    private static float resolveBackZ(TriSoup soup, float frontZ) {
        float best = -Float.MAX_VALUE;
        for (int t = 0; t < soup.count; t++) {
            if (!soup.faceOnZ[t]) {
                continue;
            }
            int o = t * 9;
            float z = (soup.data[o + 2] + soup.data[o + 5] + soup.data[o + 8]) / 3f;
            if (z < frontZ - PLANE_EPSILON && z > best) {
                best = z;
            }
        }
        float depth = (best == -Float.MAX_VALUE) ? MIN_SHELL_DEPTH : (frontZ - best);
        if (depth < MIN_SHELL_DEPTH) {
            depth = MIN_SHELL_DEPTH;
        } else if (depth > MAX_SHELL_DEPTH) {
            depth = MAX_SHELL_DEPTH;
        }
        return frontZ - depth;
    }

    private static final class TriSoup {
        float[] data = new float[512 * 9];
        int count;
        boolean[] faceOnZ = new boolean[512];

        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, minZ = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE, maxZ = -Float.MAX_VALUE;

        void add(float ax, float ay, float az,
                 float bx, float by, float bz,
                 float cx, float cy, float cz) {
            if (count * 9 + 9 > data.length) {
                float[] nd = new float[data.length * 2];
                System.arraycopy(data, 0, nd, 0, data.length);
                data = nd;
                boolean[] nf = new boolean[faceOnZ.length * 2];
                System.arraycopy(faceOnZ, 0, nf, 0, faceOnZ.length);
                faceOnZ = nf;
            }
            int o = count * 9;
            data[o] = ax;
            data[o + 1] = ay;
            data[o + 2] = az;
            data[o + 3] = bx;
            data[o + 4] = by;
            data[o + 5] = bz;
            data[o + 6] = cx;
            data[o + 7] = cy;
            data[o + 8] = cz;

            float ux = bx - ax, uy = by - ay, uz = bz - az;
            float vx = cx - ax, vy = cy - ay, vz = cz - az;
            float nx = uy * vz - uz * vy;
            float ny = uz * vx - ux * vz;
            float nz = ux * vy - uy * vx;
            float az2 = Math.abs(nz);
            faceOnZ[count] = az2 >= Math.abs(nx) && az2 >= Math.abs(ny);

            count++;
            expand(ax, ay, az);
            expand(bx, by, bz);
            expand(cx, cy, cz);
        }

        private void expand(float x, float y, float z) {
            if (x < minX) {
                minX = x;
            }
            if (y < minY) {
                minY = y;
            }
            if (z < minZ) {
                minZ = z;
            }
            if (x > maxX) {
                maxX = x;
            }
            if (y > maxY) {
                maxY = y;
            }
            if (z > maxZ) {
                maxZ = z;
            }
        }
    }

    // 坐标原样收下，不能自己减 0.5：原版 ItemRenderer 先 translate(-0.5, -0.5, -0.5) 再画原始坐标，
    // 渲染器也做同样的 translate，再减一次就偏出半格对角线。
    // 截 BEWLR 那条传的是单位矩阵，拿到的本来就是位移过的坐标；两条路坐标基准不同，改哪条都要单独验证。
    // side == null 那批要单独取一次，物品模型的面大多在这批里。
    @Nullable
    private static TriSoup collectFromQuads(BakedModel model) {
        TriSoup soup = new TriSoup();
        for (int i = -1; i < 6; i++) {
            Direction side = (i < 0) ? null : Direction.values()[i];
            List<BakedQuad> quads = model.getQuads(null, side, RANDOM);
            if (quads == null || quads.isEmpty()) {
                continue;
            }
            for (int q = 0; q < quads.size(); q++) {
                int[] data = quads.get(q).getVertices();
                int stride = data.length / 4;
                if (stride < 3) {
                    continue;
                }
                float[] px = new float[4];
                float[] py = new float[4];
                float[] pz = new float[4];
                for (int v = 0; v < 4; v++) {
                    int o = v * stride;
                    // 原样收下，不要减 0.5：那半格由渲染器的 translate 负责
                    px[v] = Float.intBitsToFloat(data[o]);
                    py[v] = Float.intBitsToFloat(data[o + 1]);
                    pz[v] = Float.intBitsToFloat(data[o + 2]);
                }
                soup.add(px[0], py[0], pz[0], px[1], py[1], pz[1], px[2], py[2], pz[2]);
                soup.add(px[0], py[0], pz[0], px[2], py[2], pz[2], px[3], py[3], pz[3]);
            }
        }
        return soup.count == 0 ? null : soup;
    }

    @Nullable
    private static TriSoup captureFromBewlr(ItemStack stack, ItemDisplayContext displayContext) {
        CaptureBuffer capture = new CaptureBuffer();
        if (!Services.client().renderCustomItem(stack, displayContext, new PoseStack(), capture,
                DUMMY_LIGHT, OverlayTexture.NO_OVERLAY)) {
            return null;
        }
        return capture.soup.count == 0 ? null : capture.soup;
    }

    private static final class CaptureBuffer implements MultiBufferSource {

        final TriSoup soup = new TriSoup();
        private final Map<RenderType, Recorder> recorders = new HashMap<>();

        @Override
        public VertexConsumer getBuffer(RenderType renderType) {
            return recorders.computeIfAbsent(renderType, t -> new Recorder(soup));
        }
    }

    // VertexConsumer 带矩阵、一次给全部属性的重载都是 default，最后转调下面这几个抽象方法，只实现这几个就够，变换后的坐标也会落到 vertex 上。
    // 每个渲染类型必须独立一个实例、各有自己的 pending：附魔物品会往光效和本体两个缓冲写同一批顶点，共用会交错成错误的四边形。
    private static final class Recorder implements VertexConsumer {

        private final TriSoup soup;
        private final float[] pending = new float[12];
        private int pendingCount;

        Recorder(TriSoup soup) {
            this.soup = soup;
        }

        @Override
        public VertexConsumer vertex(double x, double y, double z) {
            if (pendingCount < 4) {
                int o = pendingCount * 3;
                pending[o] = (float) x;
                pending[o + 1] = (float) y;
                pending[o + 2] = (float) z;
            }
            pendingCount++;
            if (pendingCount == 4) {
                soup.add(pending[0], pending[1], pending[2],
                        pending[3], pending[4], pending[5],
                        pending[6], pending[7], pending[8]);
                soup.add(pending[0], pending[1], pending[2],
                        pending[6], pending[7], pending[8],
                        pending[9], pending[10], pending[11]);
                pendingCount = 0;
            }
            return this;
        }

        @Override
        public VertexConsumer color(int red, int green, int blue, int alpha) {
            return this;
        }

        @Override
        public VertexConsumer uv(float u, float v) {
            return this;
        }

        @Override
        public VertexConsumer overlayCoords(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer uv2(int u, int v) {
            return this;
        }

        @Override
        public VertexConsumer normal(float x, float y, float z) {
            return this;
        }

        @Override
        public void endVertex() {
        }

        @Override
        public void defaultColor(int red, int green, int blue, int alpha) {
        }

        @Override
        public void unsetDefaultColor() {
        }
    }

    // 墙记在格与格之间的缝上，不占格子：记成格子的话墙格自己也算进轮廓，而且左右不对称，右侧的墙会把该镂空的格子填实。
    private static void rasterize(TriSoup soup, float minX, float minY, float spanX, float spanY,
                                  boolean[] footprint, boolean[] vWall, boolean[] hWall) {
        float invW = INNER / spanX;
        float invH = INNER / spanY;
        for (int t = 0; t < soup.count; t++) {
            int o = t * 9;
            float ax = 1f + (soup.data[o] - minX) * invW;
            float ay = 1f + (soup.data[o + 1] - minY) * invH;
            float bx = 1f + (soup.data[o + 3] - minX) * invW;
            float by = 1f + (soup.data[o + 4] - minY) * invH;
            float cx = 1f + (soup.data[o + 6] - minX) * invW;
            float cy = 1f + (soup.data[o + 7] - minY) * invH;

            if (soup.faceOnZ[t]) {
                fillTriangle(footprint, ax, ay, bx, by, cx, cy);
            } else {
                blockWall(vWall, hWall, ax, ay, bx, by);
                blockWall(vWall, hWall, bx, by, cx, cy);
                blockWall(vWall, hWall, cx, cy, ax, ay);
                // 侧壁本身也属于占用范围。这里按格标记会略微偏大，
                // 但多出来的格子会被灌水正确地判成外部，不影响最终轮廓
                markSegment(footprint, ax, ay, bx, by);
                markSegment(footprint, bx, by, cx, cy);
                markSegment(footprint, cx, cy, ax, ay);
            }
        }
    }

    // 按格区间标记，不沿段逐点采样：采样到端点会多算一格。
    // 斜墙按主轴近似、覆盖偏多：宁可多挡不能漏，漏一处灌水就会淹掉整块形状。
    private static void blockWall(boolean[] vWall, boolean[] hWall,
                                  float x0, float y0, float x1, float y1) {
        float dx = Math.abs(x1 - x0);
        float dy = Math.abs(y1 - y0);
        if (dy >= dx) {
            int col = Math.round((x0 + x1) * 0.5f);
            if (col < 0 || col > RES) {
                return;
            }
            int r0 = (int) Math.floor(Math.min(y0, y1));
            int r1 = (int) Math.ceil(Math.max(y0, y1)) - 1;
            for (int r = Math.max(0, r0); r <= Math.min(RES - 1, r1); r++) {
                vWall[r * (RES + 1) + col] = true;
            }
        } else {
            int row = Math.round((y0 + y1) * 0.5f);
            if (row < 0 || row > RES) {
                return;
            }
            int c0 = (int) Math.floor(Math.min(x0, x1));
            int c1 = (int) Math.ceil(Math.max(x0, x1)) - 1;
            for (int c = Math.max(0, c0); c <= Math.min(RES - 1, c1); c++) {
                hWall[row * RES + c] = true;
            }
        }
    }

    private static void fillTriangle(boolean[] mask,
                                     float ax, float ay, float bx, float by, float cx, float cy) {
        int x0 = clampCell((int) Math.floor(Math.min(ax, Math.min(bx, cx))));
        int x1 = clampCell((int) Math.ceil(Math.max(ax, Math.max(bx, cx))));
        int y0 = clampCell((int) Math.floor(Math.min(ay, Math.min(by, cy))));
        int y1 = clampCell((int) Math.ceil(Math.max(ay, Math.max(by, cy))));
        float area = edgeFn(ax, ay, bx, by, cx, cy);
        if (Math.abs(area) < 1.0e-7f) {
            return;
        }
        boolean neg = area < 0f;
        for (int y = y0; y <= y1; y++) {
            float py = y + 0.5f;
            for (int x = x0; x <= x1; x++) {
                float px = x + 0.5f;
                float w0 = edgeFn(bx, by, cx, cy, px, py);
                float w1 = edgeFn(cx, cy, ax, ay, px, py);
                float w2 = edgeFn(ax, ay, bx, by, px, py);
                boolean inside = neg
                        ? (w0 <= 0f && w1 <= 0f && w2 <= 0f)
                        : (w0 >= 0f && w1 >= 0f && w2 >= 0f);
                if (inside) {
                    mask[y * RES + x] = true;
                }
            }
        }
    }

    private static int clampCell(int v) {
        if (v < 1) {
            return 1;
        }
        return Math.min(v, INNER);
    }

    private static float edgeFn(float ax, float ay, float bx, float by, float px, float py) {
        return (bx - ax) * (py - ay) - (by - ay) * (px - ax);
    }

    private static void markSegment(boolean[] mask, float x0, float y0, float x1, float y1) {
        float dx = x1 - x0;
        float dy = y1 - y0;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        int steps = Math.max(1, (int) Math.ceil(len * DDA_SUBSTEPS));
        for (int i = 0; i <= steps; i++) {
            float t = (float) i / steps;
            int gx = clampCell((int) Math.floor(x0 + dx * t));
            int gy = clampCell((int) Math.floor(y0 + dy * t));
            mask[gy * RES + gx] = true;
        }
    }

    // builtin/generated 精灵的 footprint 是整块方形，形状全靠墙围出来；立方体模型的 footprint 已接近轮廓，灌水只排掉凹进去的空腔
    @Nullable
    private static boolean[] solveSilhouette(boolean[] footprint, boolean[] vWall, boolean[] hWall) {
        boolean[] outside = new boolean[RES * RES];
        int[] queue = new int[RES * RES];
        int tail = 0;

        for (int i = 0; i < RES; i++) {
            tail = seed(outside, queue, tail, i, 0);
            tail = seed(outside, queue, tail, i, RES - 1);
            tail = seed(outside, queue, tail, 0, i);
            tail = seed(outside, queue, tail, RES - 1, i);
        }

        int head = 0;
        while (head < tail) {
            int cur = queue[head++];
            int cx = cur % RES;
            int cy = cur / RES;
            if (cx > 0 && !vWall[cy * (RES + 1) + cx]) {
                tail = seed(outside, queue, tail, cx - 1, cy);
            }
            if (cx < RES - 1 && !vWall[cy * (RES + 1) + cx + 1]) {
                tail = seed(outside, queue, tail, cx + 1, cy);
            }
            if (cy > 0 && !hWall[cy * RES + cx]) {
                tail = seed(outside, queue, tail, cx, cy - 1);
            }
            if (cy < RES - 1 && !hWall[(cy + 1) * RES + cx]) {
                tail = seed(outside, queue, tail, cx, cy + 1);
            }
        }

        boolean[] mask = new boolean[RES * RES];
        int filled = 0;
        for (int i = 0; i < mask.length; i++) {
            if (footprint[i] && !outside[i]) {
                mask[i] = true;
                filled++;
            }
        }
        if (filled == 0) {
            int fp = 0;
            for (boolean v : footprint) {
                if (v) {
                    fp++;
                }
            }
            return fp == 0 ? null : footprint;
        }
        return mask;
    }

    private static int seed(boolean[] outside, int[] queue, int tail, int x, int y) {
        int idx = y * RES + x;
        if (outside[idx]) {
            return tail;
        }
        outside[idx] = true;
        queue[tail] = idx;
        return tail + 1;
    }

    private static int[] distanceField(boolean[] mask) {
        int[] dist = new int[RES * RES];
        int[] queue = new int[RES * RES];
        int head = 0, tail = 0;

        for (int y = 0; y < RES; y++) {
            for (int x = 0; x < RES; x++) {
                int idx = y * RES + x;
                if (!mask[idx]) {
                    continue;
                }
                if (x == 0 || x == RES - 1 || y == 0 || y == RES - 1
                        || !mask[idx - 1] || !mask[idx + 1]
                        || !mask[idx - RES] || !mask[idx + RES]) {
                    dist[idx] = 1;
                    queue[tail++] = idx;
                }
            }
        }
        while (head < tail) {
            int cur = queue[head++];
            int cxx = cur % RES;
            int cyy = cur / RES;
            int nd = dist[cur] + 1;
            if (cxx > 0) {
                tail = relax(mask, dist, queue, tail, cur - 1, nd);
            }
            if (cxx < RES - 1) {
                tail = relax(mask, dist, queue, tail, cur + 1, nd);
            }
            if (cyy > 0) {
                tail = relax(mask, dist, queue, tail, cur - RES, nd);
            }
            if (cyy < RES - 1) {
                tail = relax(mask, dist, queue, tail, cur + RES, nd);
            }
        }
        return dist;
    }

    private static int relax(boolean[] mask, int[] dist, int[] queue, int tail, int idx, int nd) {
        if (!mask[idx] || dist[idx] != 0) {
            return tail;
        }
        dist[idx] = nd;
        queue[tail] = idx;
        return tail + 1;
    }

    // 用格点不用格心：相邻矩形共享的角值才完全相同，不然接缝处不透明度对不上，会看到一条缝
    private static float[] cornerEdgeField(boolean[] mask, int[] dist, int maxDist) {
        int n = RES + 1;
        float[] out = new float[n * n];
        for (int gy = 0; gy < n; gy++) {
            for (int gx = 0; gx < n; gx++) {
                float sum = 0f;
                int cnt = 0;
                for (int dy = -1; dy <= 0; dy++) {
                    for (int dx = -1; dx <= 0; dx++) {
                        int cxx = gx + dx;
                        int cyy = gy + dy;
                        if (cxx < 0 || cxx >= RES || cyy < 0 || cyy >= RES) {
                            sum += 1f;
                            cnt++;
                            continue;
                        }
                        int idx = cyy * RES + cxx;
                        if (!mask[idx]) {
                            sum += 1f;
                        } else {
                            sum += 1f - (float) (dist[idx] - 1) / maxDist;
                        }
                        cnt++;
                    }
                }
                out[gy * n + gx] = cnt == 0 ? 1f : sum / cnt;
            }
        }
        return out;
    }

    // 边缘一圈档位变化密，留下许多小矩形跟住形状；内部大片同档合成几块，顶点省在这里
    private static float[] greedyMesh(boolean[] mask, int[] dist, int maxDist, float[] cornerEdge,
                                      float originX, float originY, float cellW, float cellH) {
        int n = RES + 1;
        int[] band = new int[RES * RES];
        for (int i = 0; i < mask.length; i++) {
            if (!mask[i]) {
                band[i] = -1;
                continue;
            }
            float e = 1f - (float) (dist[i] - 1) / maxDist;
            int b = (int) (e * (ALPHA_BANDS - 1) + 0.5f);
            band[i] = Math.max(0, Math.min(ALPHA_BANDS - 1, b));
        }

        boolean[] used = new boolean[RES * RES];
        List<float[]> rects = new ArrayList<>();

        for (int y = 0; y < RES; y++) {
            for (int x = 0; x < RES; x++) {
                int idx = y * RES + x;
                if (used[idx] || band[idx] < 0) {
                    continue;
                }
                int b = band[idx];

                int w = 1;
                while (x + w < RES) {
                    int t = idx + w;
                    if (used[t] || band[t] != b) {
                        break;
                    }
                    w++;
                }
                int h = 1;
                outer:
                while (y + h < RES) {
                    int rowBase = (y + h) * RES + x;
                    for (int k = 0; k < w; k++) {
                        if (used[rowBase + k] || band[rowBase + k] != b) {
                            break outer;
                        }
                    }
                    h++;
                }
                for (int yy = 0; yy < h; yy++) {
                    int rowBase = (y + yy) * RES + x;
                    for (int xx = 0; xx < w; xx++) {
                        used[rowBase + xx] = true;
                    }
                }

                float rx0 = originX + x * cellW;
                float ry0 = originY + y * cellH;
                float rx1 = originX + (x + w) * cellW;
                float ry1 = originY + (y + h) * cellH;
                rects.add(new float[]{
                        rx0, ry0, rx1, ry1,
                        cornerEdge[y * n + x],
                        cornerEdge[y * n + (x + w)],
                        cornerEdge[(y + h) * n + (x + w)],
                        cornerEdge[(y + h) * n + x]
                });
            }
        }

        float[] out = new float[rects.size() * RECT_STRIDE];
        for (int i = 0; i < rects.size(); i++) {
            System.arraycopy(rects.get(i), 0, out, i * RECT_STRIDE, RECT_STRIDE);
        }
        return out;
    }

    // 共线的要合并：轮廓边段是顶点量的大头（描边、侧缘、发光晕各画一遍），一面盾不合并约五十条，合并后二三十条
    private static float[] traceOutline(boolean[] mask, float originX, float originY,
                                        float cellW, float cellH) {
        List<float[]> segs = new ArrayList<>();

        for (int y = 0; y <= RES; y++) {
            int runStart = -1;
            int runDir = 0;
            for (int x = 0; x <= RES; x++) {
                int dir = 0;
                if (x < RES) {
                    boolean below = y > 0 && mask[(y - 1) * RES + x];
                    boolean above = y < RES && mask[y * RES + x];
                    if (below && !above) {
                        dir = 1;
                    } else if (above && !below) {
                        dir = -1;
                    }
                }
                if (dir != runDir) {
                    if (runDir != 0) {
                        segs.add(new float[]{
                                originX + runStart * cellW, originY + y * cellH,
                                originX + x * cellW, originY + y * cellH,
                                0f, runDir
                        });
                    }
                    runStart = x;
                    runDir = dir;
                }
            }
        }

        for (int x = 0; x <= RES; x++) {
            int runStart = -1;
            int runDir = 0;
            for (int y = 0; y <= RES; y++) {
                int dir = 0;
                if (y < RES) {
                    boolean left = x > 0 && mask[y * RES + (x - 1)];
                    boolean right = x < RES && mask[y * RES + x];
                    if (left && !right) {
                        dir = 1;
                    } else if (right && !left) {
                        dir = -1;
                    }
                }
                if (dir != runDir) {
                    if (runDir != 0) {
                        segs.add(new float[]{
                                originX + x * cellW, originY + runStart * cellH,
                                originX + x * cellW, originY + y * cellH,
                                runDir, 0f
                        });
                    }
                    runStart = y;
                    runDir = dir;
                }
            }
        }

        float[] out = new float[segs.size() * EDGE_STRIDE];
        for (int i = 0; i < segs.size(); i++) {
            System.arraycopy(segs.get(i), 0, out, i * EDGE_STRIDE, EDGE_STRIDE);
        }
        return out;
    }

    private static float[] boxEdges(float halfW, float halfH) {
        return new float[]{
                -halfW, halfH, halfW, halfH, 0f, 1f,
                -halfW, -halfH, halfW, -halfH, 0f, -1f,
                -halfW, -halfH, -halfW, halfH, -1f, 0f,
                halfW, -halfH, halfW, halfH, 1f, 0f
        };
    }

    private static float[] pickAnchors(boolean[] mask, int[] dist,
                                       float originX, float originY, float cellW, float cellH) {
        List<float[]> pool = new ArrayList<>();
        for (int y = 0; y < RES; y++) {
            for (int x = 0; x < RES; x++) {
                int idx = y * RES + x;
                if (mask[idx] && dist[idx] >= ANCHOR_MIN_DIST) {
                    pool.add(new float[]{
                            originX + (x + 0.5f) * cellW,
                            originY + (y + 0.5f) * cellH
                    });
                }
            }
        }
        if (pool.isEmpty()) {
            return new float[]{0f, 0f};
        }
        int take = Math.min(MAX_ANCHORS, pool.size());
        int step = Math.max(1, pool.size() / take);
        float[] out = new float[take * ANCHOR_STRIDE];
        for (int i = 0; i < take; i++) {
            float[] p = pool.get(Math.min(pool.size() - 1, i * step));
            out[i * ANCHOR_STRIDE] = p[0];
            out[i * ANCHOR_STRIDE + 1] = p[1];
        }
        return out;
    }
}
