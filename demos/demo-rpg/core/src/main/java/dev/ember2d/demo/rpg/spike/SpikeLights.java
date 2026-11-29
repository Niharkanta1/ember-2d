package dev.ember2d.demo.rpg.spike;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.Mesh;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.VertexAttribute;
import com.badlogic.gdx.graphics.VertexAttributes;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.glutils.FrameBuffer;
import com.badlogic.gdx.graphics.glutils.ShaderProgram;
import com.badlogic.gdx.math.Matrix4;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.IntArray;
import dev.ember2d.render.LayerContent;

/**
 * S-05 spike (throwaway): a lightmap with batched point/spot lights and CPU-extruded alpha-mask shadows with
 * penumbra fins. Not engine code.
 */
final class SpikeLights implements LayerContent, Disposable {

    static final class L {
        float x, y, r, cr, cg, cb, intensity = 1f, angle, inner = 0f, outer = 0f, falloff = 1f, source = 0.3f;
        boolean spot, shadows;
    }

    private static final String LIGHT_V = """
            attribute vec2 a_position;
            attribute vec4 a_color;
            attribute vec2 a_local;
            attribute vec4 a_params;
            attribute vec2 a_dir;
            uniform mat4 u_proj;
            varying vec4 v_color;
            varying vec2 v_local;
            varying vec4 v_params;
            varying vec2 v_dir;
            void main() {
                v_color = a_color; v_local = a_local; v_params = a_params; v_dir = a_dir;
                gl_Position = u_proj * vec4(a_position, 0.0, 1.0);
            }
            """;
    private static final String LIGHT_F = """
            #ifdef GL_ES
            precision mediump float;
            #endif
            varying vec4 v_color;
            varying vec2 v_local;
            varying vec4 v_params;
            varying vec2 v_dir;
            uniform float u_scale;
            void main() {
                float d2 = dot(v_local, v_local);
                float a = clamp(1.0 - d2, 0.0, 1.0);
                a = pow(a * a, v_params.z);
                if (v_params.w > 0.5) {
                    float len = max(sqrt(d2), 0.0001);
                    float c = dot(v_local / len, v_dir);
                    a *= smoothstep(v_params.y, v_params.x, c);
                }
                gl_FragColor = vec4(v_color.rgb * a * u_scale, 0.0);
            }
            """;
    private static final String SHADOW_V = """
            attribute vec2 a_position;
            attribute float a_alpha;
            uniform mat4 u_proj;
            varying float v_alpha;
            void main() { v_alpha = a_alpha; gl_Position = u_proj * vec4(a_position, 0.0, 1.0); }
            """;
    private static final String SHADOW_F = """
            #ifdef GL_ES
            precision mediump float;
            #endif
            varying float v_alpha;
            void main() { gl_FragColor = vec4(0.0, 0.0, 0.0, v_alpha); }
            """;
    private static final int LIGHT_FLOATS = 14;

    final float[] ambient = {0.12f, 0.12f, 0.2f};
    boolean twoX;
    float scale = 1f;
    String layer = "lighting";

    // static occluders: axis-aligned boxes in a grid
    float[] boxes = new float[0];   // x, y, w, h
    int boxCount;
    private float cell = 4f;
    private float gridX;
    private float gridY;
    private int gridW;
    private int gridH;
    private IntArray[] grid;
    private int[] stamp = new int[0];
    private int stampId;

    // stats
    long buildNanos;
    long gpuNanos;
    int shadowQuads;
    int fins;
    int segmentsTested;
    int drawCalls;
    boolean sync;
    boolean scissor;

    private ShaderProgram lightShader;
    private ShaderProgram shadowShader;
    private Mesh lightMesh;
    private Mesh shadowMesh;
    private float[] lv = new float[LIGHT_FLOATS * 4 * 1024];
    private float[] sv = new float[3 * 6 * 4096];
    private int sn;
    private FrameBuffer fbo;
    private final Matrix4 proj = new Matrix4();
    private float left, bottom, width, height;

    void setBoxes(float[] b, int count) {
        boxes = b;
        boxCount = count;
        float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
        for (int i = 0; i < count; i++) {
            minX = Math.min(minX, b[i * 4]);
            minY = Math.min(minY, b[i * 4 + 1]);
            maxX = Math.max(maxX, b[i * 4] + b[i * 4 + 2]);
            maxY = Math.max(maxY, b[i * 4 + 1] + b[i * 4 + 3]);
        }
        gridX = minX;
        gridY = minY;
        gridW = Math.max(1, (int) ((maxX - minX) / cell) + 1);
        gridH = Math.max(1, (int) ((maxY - minY) / cell) + 1);
        grid = new IntArray[gridW * gridH];
        for (int i = 0; i < count; i++) {
            int c0 = (int) ((b[i * 4] - gridX) / cell), c1 = (int) ((b[i * 4] + b[i * 4 + 2] - gridX) / cell);
            int r0 = (int) ((b[i * 4 + 1] - gridY) / cell), r1 = (int) ((b[i * 4 + 1] + b[i * 4 + 3] - gridY) / cell);
            for (int r = r0; r <= r1; r++) {
                for (int c = c0; c <= c1; c++) {
                    int k = r * gridW + c;
                    if (grid[k] == null) {
                        grid[k] = new IntArray(4);
                    }
                    grid[k].add(i);
                }
            }
        }
        stamp = new int[count];
    }

    private void init() {
        ShaderProgram.pedantic = false;
        lightShader = new ShaderProgram(LIGHT_V, LIGHT_F);
        if (!lightShader.isCompiled()) {
            throw new IllegalStateException("light shader: " + lightShader.getLog());
        }
        shadowShader = new ShaderProgram(SHADOW_V, SHADOW_F);
        if (!shadowShader.isCompiled()) {
            throw new IllegalStateException("shadow shader: " + shadowShader.getLog());
        }
        lightMesh = new Mesh(false, 4 * 1024, 6 * 1024,
                new VertexAttribute(VertexAttributes.Usage.Position, 2, "a_position"),
                new VertexAttribute(VertexAttributes.Usage.Generic, 4, "a_color"),
                new VertexAttribute(VertexAttributes.Usage.Generic, 2, "a_local"),
                new VertexAttribute(VertexAttributes.Usage.Generic, 4, "a_params"),
                new VertexAttribute(VertexAttributes.Usage.Generic, 2, "a_dir"));
        short[] idx = new short[6 * 1024];
        for (int i = 0, v = 0; i < idx.length; i += 6, v += 4) {
            idx[i] = (short) v;
            idx[i + 1] = (short) (v + 1);
            idx[i + 2] = (short) (v + 2);
            idx[i + 3] = (short) (v + 2);
            idx[i + 4] = (short) (v + 3);
            idx[i + 5] = (short) v;
        }
        lightMesh.setIndices(idx);
        shadowMesh = new Mesh(false, 6 * 4096, 0,
                new VertexAttribute(VertexAttributes.Usage.Position, 2, "a_position"),
                new VertexAttribute(VertexAttributes.Usage.Generic, 1, "a_alpha"));
    }

    /** Builds the lightmap; call outside the world pass (LATE). */
    void build(L[] lights, int count, float viewX, float viewY, float viewW, float viewH, int imageW, int imageH) {
        if (lightShader == null) {
            init();
        }
        long t0 = System.nanoTime();
        int pw = Math.max(1, Math.round(imageW * scale));
        int ph = Math.max(1, Math.round(imageH * scale));
        if (fbo == null || fbo.getWidth() != pw || fbo.getHeight() != ph) {
            if (fbo != null) {
                fbo.dispose();
            }
            fbo = new FrameBuffer(Pixmap.Format.RGBA8888, pw, ph, false);
            fbo.getColorBufferTexture().setFilter(Texture.TextureFilter.Linear, Texture.TextureFilter.Linear);
        }
        left = viewX;
        bottom = viewY;
        width = viewW;
        height = viewH;
        proj.setToOrtho2D(left, bottom, width, height);
        shadowQuads = 0;
        fins = 0;
        segmentsTested = 0;
        drawCalls = 0;
        long cpu = 0;
        if (sync) {
            Gdx.gl.glFinish();
        }
        long g0 = System.nanoTime();
        fbo.begin();
        float k = twoX ? 0.5f : 1f;
        GL20 gl = Gdx.gl;
        gl.glClearColor(ambient[0] * k, ambient[1] * k, ambient[2] * k, 1f);
        gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        gl.glEnable(GL20.GL_BLEND);
        // shadowed lights, one by one
        int unshadowed = 0;
        for (int i = 0; i < count; i++) {
            L l = lights[i];
            if (!visible(l)) {
                continue;
            }
            if (!l.shadows) {
                continue;
            }
            long c0 = System.nanoTime();
            sn = 0;
            extrude(l);
            cpu += System.nanoTime() - c0;
            // scissor to the light's bounds in lightmap pixels
            if (scissor) {
                float sx = fbo.getWidth() / width, sy = fbo.getHeight() / height;
                int x0 = Math.max(0, (int) ((l.x - l.r - left) * sx)), y0 = Math.max(0, (int) ((l.y - l.r - bottom) * sy));
                int x1 = Math.min(fbo.getWidth(), (int) Math.ceil((l.x + l.r - left) * sx));
                int y1 = Math.min(fbo.getHeight(), (int) Math.ceil((l.y + l.r - bottom) * sy));
                gl.glEnable(GL20.GL_SCISSOR_TEST);
                gl.glScissor(x0, y0, Math.max(0, x1 - x0), Math.max(0, y1 - y0));
            }
            // 1. alpha = 1 in the light's bounds
            gl.glColorMask(false, false, false, true);
            gl.glDisable(GL20.GL_BLEND);
            int mark = sn;
            quad(l.x - l.r, l.y - l.r, l.x + l.r, l.y + l.r, 1f);
            shadowShader.bind();
            shadowShader.setUniformMatrix("u_proj", proj);
            shadowMesh.setVertices(sv, mark * 3, (sn - mark) * 3);
            shadowMesh.render(shadowShader, GL20.GL_TRIANGLES);
            drawCalls++;
            // 2. multiply alpha by the shadows
            if (mark > 0) {
                gl.glEnable(GL20.GL_BLEND);
                gl.glBlendFunc(GL20.GL_ZERO, GL20.GL_ONE_MINUS_SRC_ALPHA);
                shadowMesh.setVertices(sv, 0, mark * 3);
                shadowMesh.render(shadowShader, GL20.GL_TRIANGLES);
                drawCalls++;
            }
            // 3. add the light where alpha says
            gl.glEnable(GL20.GL_BLEND);
            gl.glColorMask(true, true, true, false);
            gl.glBlendFunc(GL20.GL_DST_ALPHA, GL20.GL_ONE);
            int n = lightVerts(l, 0);
            drawLights(n, k);
            gl.glDisable(GL20.GL_SCISSOR_TEST);
        }
        // unshadowed lights: one draw
        gl.glColorMask(true, true, true, false);
        gl.glBlendFunc(GL20.GL_ONE, GL20.GL_ONE);
        int n = 0;
        for (int i = 0; i < count; i++) {
            L l = lights[i];
            if (!l.shadows && visible(l)) {
                n = lightVerts(l, n);
                unshadowed++;
            }
        }
        if (n > 0) {
            drawLights(n, k);
        }
        gl.glColorMask(true, true, true, true);
        gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);
        fbo.end();
        if (sync) {
            gl.glFinish();
        }
        gpuNanos = System.nanoTime() - g0 - cpu;
        buildNanos = System.nanoTime() - t0;
        buildCpu = cpu;
    }

    long buildCpu;

    private boolean visible(L l) {
        return l.x + l.r >= left && l.x - l.r <= left + width && l.y + l.r >= bottom && l.y - l.r <= bottom + height;
    }

    private void drawLights(int verts, float k) {
        lightShader.bind();
        lightShader.setUniformMatrix("u_proj", proj);
        lightShader.setUniformf("u_scale", k);
        lightMesh.setVertices(lv, 0, verts * LIGHT_FLOATS);
        lightMesh.render(lightShader, GL20.GL_TRIANGLES, 0, verts / 4 * 6);
        drawCalls++;
    }

    private int lightVerts(L l, int n) {
        float ca = (float) Math.cos(Math.toRadians(l.angle)), sa = (float) Math.sin(Math.toRadians(l.angle));
        float ci = (float) Math.cos(Math.toRadians(l.inner)), co = (float) Math.cos(Math.toRadians(l.outer));
        float[][] corners = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
        for (float[] c : corners) {
            int o = n * LIGHT_FLOATS;
            lv[o] = l.x + c[0] * l.r;
            lv[o + 1] = l.y + c[1] * l.r;
            lv[o + 2] = l.cr * l.intensity;
            lv[o + 3] = l.cg * l.intensity;
            lv[o + 4] = l.cb * l.intensity;
            lv[o + 5] = 1f;
            lv[o + 6] = c[0];
            lv[o + 7] = c[1];
            lv[o + 8] = ci;
            lv[o + 9] = co;
            lv[o + 10] = l.falloff;
            lv[o + 11] = l.spot ? 1f : 0f;
            lv[o + 12] = ca;
            lv[o + 13] = sa;
            n++;
        }
        return n;
    }

    /** Shadow quads from the back edges of boxes in range, plus a penumbra fin at each silhouette vertex. */
    private void extrude(L l) {
        stampId++;
        float ext = scissor ? l.r * 1.5f : l.r * 3f;   // past the light's square bounds from any point inside
        int c0 = Math.max(0, (int) ((l.x - l.r - gridX) / cell)), c1 = Math.min(gridW - 1, (int) ((l.x + l.r - gridX) / cell));
        int r0 = Math.max(0, (int) ((l.y - l.r - gridY) / cell)), r1 = Math.min(gridH - 1, (int) ((l.y + l.r - gridY) / cell));
        for (int r = r0; r <= r1; r++) {
            for (int c = c0; c <= c1; c++) {
                IntArray list = grid[r * gridW + c];
                if (list == null) {
                    continue;
                }
                for (int i = 0; i < list.size; i++) {
                    int b = list.get(i);
                    if (stamp[b] == stampId) {
                        continue;
                    }
                    stamp[b] = stampId;
                    box(l, b, ext);
                }
            }
        }
    }

    private final float[] px = new float[4];
    private final float[] py = new float[4];
    private final boolean[] casts = new boolean[4];

    private void box(L l, int b, float ext) {
        float x = boxes[b * 4], y = boxes[b * 4 + 1], w = boxes[b * 4 + 2], h = boxes[b * 4 + 3];
        if (l.x > x - l.r && l.x < x + w + l.r && l.y > y - l.r && l.y < y + h + l.r) {
            // corners counter-clockwise
            px[0] = x; py[0] = y; px[1] = x + w; py[1] = y; px[2] = x + w; py[2] = y + h; px[3] = x; py[3] = y + h;
            if (l.x > x && l.x < x + w && l.y > y && l.y < y + h) {
                return;   // light inside the occluder
            }
            for (int e = 0; e < 4; e++) {
                segmentsTested++;
                int j = (e + 1) & 3;
                float ex = px[j] - px[e], ey = py[j] - py[e];
                float nx = ey, ny = -ex;   // outward normal for counter-clockwise
                casts[e] = nx * (px[e] - l.x) + ny * (py[e] - l.y) > 0f;   // back edge: faces away
                if (casts[e]) {
                    shadowQuad(l, px[e], py[e], px[j], py[j], ext);
                }
            }
            if (l.source > 0f) {
                for (int v = 0; v < 4; v++) {
                    int prev = (v + 3) & 3;
                    if (casts[prev] != casts[v]) {
                        // the shadow lies on the side of the casting edge
                        int other = casts[v] ? (v + 1) & 3 : prev;
                        fin(l, px[v], py[v], px[other], py[other], ext);
                    }
                }
            }
        }
    }

    private void shadowQuad(L l, float ax, float ay, float bx, float by, float ext) {
        float dax = ax - l.x, day = ay - l.y, la = (float) Math.sqrt(dax * dax + day * day);
        float dbx = bx - l.x, dby = by - l.y, lb = (float) Math.sqrt(dbx * dbx + dby * dby);
        float a2x = ax + dax / la * ext, a2y = ay + day / la * ext;
        float b2x = bx + dbx / lb * ext, b2y = by + dby / lb * ext;
        tri(ax, ay, 1f, bx, by, 1f, b2x, b2y, 1f);
        tri(b2x, b2y, 1f, a2x, a2y, 1f, ax, ay, 1f);
        shadowQuads++;
    }

    private void fin(L l, float vx, float vy, float ox, float oy, float ext) {
        float dx = vx - l.x, dy = vy - l.y, len = (float) Math.sqrt(dx * dx + dy * dy);
        dx /= len;
        dy /= len;
        float side = dx * (oy - vy) - dy * (ox - vx);   // >0: shadow to the left of the ray
        float theta = (float) Math.atan2(l.source, len) * (side > 0 ? -1f : 1f);
        float cs = (float) Math.cos(theta), sn2 = (float) Math.sin(theta);
        float rx = dx * cs - dy * sn2, ry = dx * sn2 + dy * cs;
        tri(vx, vy, 1f, vx + dx * ext, vy + dy * ext, 1f, vx + rx * ext, vy + ry * ext, 0f);
        fins++;
    }

    private void tri(float x1, float y1, float a1, float x2, float y2, float a2, float x3, float y3, float a3) {
        if ((sn + 3) * 3 > sv.length) {
            return;   // spike: cap
        }
        int o = sn * 3;
        sv[o] = x1; sv[o + 1] = y1; sv[o + 2] = a1;
        sv[o + 3] = x2; sv[o + 4] = y2; sv[o + 5] = a2;
        sv[o + 6] = x3; sv[o + 7] = y3; sv[o + 8] = a3;
        sn += 3;
    }

    private void quad(float x0, float y0, float x1, float y1, float a) {
        tri(x0, y0, a, x1, y0, a, x1, y1, a);
        tri(x1, y1, a, x0, y1, a, x0, y0, a);
    }

    @Override
    public void drawLayer(String layerName, Batch batch) {
        if (!layer.equals(layerName) || fbo == null) {
            return;
        }
        int src = batch.getBlendSrcFunc(), dst = batch.getBlendDstFunc();
        batch.setBlendFunction(GL20.GL_DST_COLOR, twoX ? GL20.GL_SRC_COLOR : GL20.GL_ZERO);
        Texture t = fbo.getColorBufferTexture();
        batch.draw(t, left, bottom, width, height, 0, 0, t.getWidth(), t.getHeight(), false, true);
        batch.setBlendFunction(src, dst);
    }

    @Override
    public void dispose() {
        if (fbo != null) {
            fbo.dispose();
        }
        if (lightShader != null) {
            lightShader.dispose();
            shadowShader.dispose();
            lightMesh.dispose();
            shadowMesh.dispose();
        }
    }
}
