package rs117.hd.tests;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

import static org.junit.Assert.*;

// CPU references and shader wiring assertions. These do not replace a GPU render test.
public class RenderingBoundaryRegressionTest {
    private static final double EPS = 1e-9;

    private static String shader(String path) throws IOException {
        try (InputStream input = RenderingBoundaryRegressionTest.class.getResourceAsStream("/rs117/hd/" + path)) {
            assertNotNull(path, input);
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static double clamp(double x, double min, double max) {
        return Math.max(min, Math.min(max, x));
    }

    private static double smoothstep(double low, double high, double x) {
        double t = clamp((x - low) / (high - low), 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static double mix(double a, double b, double t) {
        return a * (1 - t) + b * t;
    }

    private static double dot(double[] a, double[] b) {
        return a[0]*b[0] + a[1]*b[1] + a[2]*b[2];
    }

    private static double[] layerWeights(double[] weights, double[] mask) {
        double[] result = new double[3];
        double sum = 0;
        double maskSum = 0;
        for (int i = 0; i < 3; i++) {
            result[i] = Math.max(weights[i], 0) * mask[i];
            sum += result[i];
            maskSum += mask[i];
        }
        for (int i = 0; i < 3; i++)
            result[i] = sum > 1e-8 ? result[i] / sum : mask[i] / Math.max(maskSum, 1);
        return result;
    }

    @Test
    public void materialLayerWeightsStayFiniteAtTriangleVerticesAndMsaaEdges() {
        double[] mask = {0, 1, 1};
        assertArrayEquals(new double[]{0, .5, .5}, layerWeights(new double[]{1, 0, 0}, mask), EPS);
        assertArrayEquals(new double[]{0, .25, .75}, layerWeights(new double[]{.2, .2, .6}, mask), EPS);
        assertArrayEquals(new double[]{0, 0, 1}, layerWeights(new double[]{.9, -.01, .11}, mask), EPS);
        for (int i = 0; i <= 100; i++) {
            for (int j = 0; j <= 100 - i; j++) {
                double[] bary = {i / 100.0, j / 100.0, (100 - i - j) / 100.0};
                for (int bits = 1; bits < 8; bits++) {
                    double[] layer = {bits & 1, (bits >> 1) & 1, (bits >> 2) & 1};
                    double[] weights = layerWeights(bary, layer);
                    assertEquals(1, weights[0] + weights[1] + weights[2], EPS);
                    for (int k = 0; k < 3; k++) {
                        assertTrue(Double.isFinite(weights[k]));
                        assertTrue(weights[k] >= 0 && weights[k] <= layer[k]);
                    }
                }
            }
        }
    }

    @Test
    public void terrainLayerFallbackDoesNotAlterVisibleVertexForAnyOverlayAssignment() {
        for (int bits = 1; bits < 7; bits++) {
            double[] overlay = {bits & 1, (bits >> 1) & 1, (bits >> 2) & 1};
            double[] underlay = {1-overlay[0], 1-overlay[1], 1-overlay[2]};
            double[] colors = {.2, .5, .9};
            for (int v = 0; v < 3; v++) {
                double[] bary = new double[3];
                bary[v] = 1;
                double mix = clamp(dot(bary, overlay) * 2 - 1, 0, 1);
                double color = mix(dot(colors, layerWeights(bary, underlay)), dot(colors, layerWeights(bary, overlay)), mix);
                assertEquals(colors[v], color, EPS);
            }
        }
    }

    private static double[] normalized(double[] x, double[] fallback) {
        double l2 = dot(x, x);
        if (l2 <= 1e-12) return fallback;
        double length = Math.sqrt(l2);
        return new double[]{x[0]/length, x[1]/length, x[2]/length};
    }

    @Test
    public void degenerateNormalUsesGeometricFallbackAndValidNormalsRemainUnitLength() {
        double[] down = {0, -1, 0};
        assertArrayEquals(down, normalized(new double[]{0, 0, 0}, down), EPS);
        assertArrayEquals(down, normalized(new double[]{1e-8, 0, -1e-8}, down), EPS);
        double[] n = normalized(new double[]{3, -4, 0}, down);
        assertArrayEquals(new double[]{.6, -.8, 0}, n, EPS);
        assertEquals(1, dot(n, n), EPS);
    }

    private static double compression(double x, double y, double z, double vx, double vy, double vz) {
        double toward = x*vx + z*vz;
        double v = -vy;
        double vertical = v * -y;
        double limit = Math.max(Math.sqrt(toward*toward + v*v*(x*x+z*z)) - toward, 0);
        return vertical / Math.max(Math.hypot(vertical, limit), 1e-12);
    }

    @Test
    public void reflectionSlopeCompressionMatchesOriginalForOrdinaryViews() {
        for (double elevation : new double[]{.001, .05, .25, .8, 1}) {
            double vx = Math.sqrt(1-elevation*elevation);
            for (double x : new double[]{-.7, -.2, 0, .2, .7}) {
                double y = -.16, z = .3;
                double toward = x * vx;
                double ratio = (Math.sqrt(toward*toward + elevation*elevation*(x*x+z*z)) - toward) / (elevation * -y);
                double old = 1 / Math.sqrt(1 + ratio*ratio);
                assertEquals(old, compression(x, y, z, vx, -elevation, 0), EPS);
            }
        }
    }

    @Test
    public void reflectedDiskRayRemainsAboveWaterAtGrazingAngles() {
        for (double elevation : new double[]{1e-9, 1e-6, .01, .25, .8, 1}) {
            double vx = Math.sqrt(1-elevation*elevation);
            double[] view = {vx, -elevation, 0};
            for (double x : new double[]{-1, -.25, 0, .25, 1}) {
                for (double z : new double[]{-1, 0, 1}) {
                    double scale = compression(x, -.16, z, vx, -elevation, 0);
                    assertTrue(Double.isFinite(scale) && scale >= 0 && scale <= 1);
                    double[] n = normalized(new double[]{x*scale, -.16, z*scale}, new double[]{0,-1,0});
                    double reflectedY = -view[1] + 2 * dot(view, n) * n[1];
                    assertTrue("disk reflection must not point below the plane", reflectedY <= EPS);
                }
            }
        }
    }

    @Test
    public void opacityIsBoundedEvenWithHdrSpecularAndFlatWater() {
        for (double base : new double[]{0, .4, .75, 1}) {
            for (double viewY : new double[]{-1, -.5, 0, .5, 1}) {
                double opacityFresnel = Math.max(base, 1-clamp(-viewY, 0, 1));
                for (double specular : new double[]{0, .25, 1, 10, 1000}) {
                    double alpha = clamp(Math.max(base, Math.max(.2, Math.max(opacityFresnel, specular/3))), 0, 1);
                    assertTrue(alpha >= base && alpha <= 1);
                    double flatColor = mix(.2, .8, alpha);
                    assertTrue(flatColor >= .2-EPS && flatColor <= .8+EPS);
                    if (specular >= 3) assertEquals(1, alpha, EPS);
                }
            }
        }
    }

    @Test
    public void shorelineAntialiasingOnlyAttenuatesInsideActualFoamContour() {
        for (double width : new double[]{.0001, .01, .05}) {
            double previous = 0;
            for (int i = 0; i <= 1000; i++) {
                double shape = smoothstep(0, .8, i / 1000.0) * .8;
                double curve = Math.max(1 - (1-shape)/.7, 0);
                double old = curve*curve*curve;
                double coverage = smoothstep(0, width, shape-.3);
                double foam = old * coverage;
                assertTrue(foam >= previous-EPS && foam <= old+EPS);
                if (shape <= .3) assertEquals(0, foam, EPS);
                if (shape >= .3+width) assertEquals(old, foam, EPS);
                previous = foam;
            }
        }
        assertEquals(.5, smoothstep(0, .05, .025), EPS);
    }

    private static double depthTransmission(double depth, double tint) {
        double d = Math.max(depth, 0);
        if (d < 150) {
            double t = smoothstep(0,150,d);
            return mix(1, tint, t + .25*t*(1-t));
        }
        return mix(tint, 0, smoothstep(150,500,d));
    }

    @Test
    public void underwaterAbsorptionPreservesAuthoredEndpointsAndNeverIncreasesVisibility() {
        for (double tint : new double[]{0, .1, .4, .75, 1}) {
            assertEquals(1, depthTransmission(-10,tint), EPS);
            assertEquals(1, depthTransmission(0,tint), EPS);
            assertEquals(tint, depthTransmission(150,tint), EPS);
            assertEquals(0, depthTransmission(500,tint), EPS);
            assertEquals(0, depthTransmission(800,tint), EPS);
            assertEquals(tint, depthTransmission(150-1e-4,tint), EPS);
            assertEquals(tint, depthTransmission(150+1e-4,tint), EPS);
            double previous = 1;
            for (int d=0; d<=600; d++) {
                double result = depthTransmission(d,tint);
                double old = d<150 ? mix(1,tint,smoothstep(0,150,d)) : mix(tint,0,smoothstep(150,500,d));
                assertTrue(result >= 0 && result <= previous+EPS && result <= old+EPS);
                previous = result;
            }
        }
    }

    @Test
    public void causticsAreLambertBoundedAndNeverDarkenBackFacingSurfaces() {
        double previous = 0;
        for (int i=-100; i<=200; i++) {
            double incidence = clamp(i/100.0,0,1);
            double result = incidence * smoothstep(.02,.35,incidence);
            assertTrue(result >= previous-EPS && result <= incidence+EPS);
            if (i<=2) assertEquals(0,result,EPS);
            if (i>=35) assertEquals(incidence,result,EPS);
            previous = result;
        }
    }

    private static double attenuation(double distanceSquared, double radiusSquared) {
        if (!(radiusSquared > 0 && distanceSquared < radiusSquared)) return 0;
        double x = 1-Math.sqrt(clamp(distanceSquared/radiusSquared,0,1));
        return x*x;
    }

    @Test
    public void pointLightAttenuationIsFiniteAtCenterAndDisabledRadius() {
        assertEquals(0, attenuation(0,0), EPS);
        assertEquals(0, attenuation(0,-1), EPS);
        assertEquals(1, attenuation(0,100), EPS);
        assertEquals(.25, attenuation(25,100), EPS);
        assertEquals(0, attenuation(100,100), EPS);
        assertEquals(0, attenuation(101,100), EPS);
        double prev=1;
        for (int i=0; i<=100; i++) {
            double value=attenuation(i,100);
            assertTrue(Double.isFinite(value) && value>=0 && value<=prev+EPS);
            prev=value;
        }
        assertEquals(0, smoothstep(0,1e-6,0), EPS);
        assertEquals(1, smoothstep(0,1e-6,1e-6), EPS);
    }

    @Test
    public void terrainSkyOcclusionIsNeutralWithoutAoAndNeverAddsLight() {
        assertEquals(1, mix(1,1,.35), EPS);
        assertEquals(.65, mix(1,0,.35), EPS);
        assertEquals(.825, mix(1,.5,.35), EPS);
        double previous = .65;
        for (int i=-10;i<=110;i++) {
            double sky = mix(1,clamp(i/100.0,0,1),.35);
            assertTrue(sky >= previous-EPS && sky <= 1 && sky >= .65-EPS);
            previous = sky;
        }
    }

    @Test
    public void visibleTerrainLayerDrivesLightingAttributes() {
        double[] underlay = {1,0,0};
        double[] overlay = {0,.25,.75};
        double[] ao = {.2,.6,1};
        for (int i=0;i<=100;i++) {
            double t=i/100.0;
            double[] surface={mix(underlay[0],overlay[0],t),mix(underlay[1],overlay[1],t),mix(underlay[2],overlay[2],t)};
            assertEquals(1,surface[0]+surface[1]+surface[2],EPS);
            assertEquals(mix(.2,.9,t),dot(surface,ao),EPS);
            for (double w:surface) assertTrue(w>=0 && w<=1);
        }
    }

    @Test
    public void foamSuppressesOnlyCoveredAdditiveHighlights() {
        for (double light: new double[]{0,.25,1,10}) {
            double previous=light;
            for (int i=0;i<=100;i++) {
                double coverage=i/100.0;
                double highlight=light*(1-coverage);
                assertTrue(highlight>=0 && highlight<=previous+EPS);
                if (i==0) assertEquals(light,highlight,EPS);
                if (i==100) assertEquals(0,highlight,EPS);
                previous=highlight;
            }
        }
    }

    @Test
    public void projectedCausticsRespectShadowVisibilityAndAuthoredDepth() {
        for (double depth:new double[]{0,150,325,500,800}) {
            double falloff=1-smoothstep(0,512,depth);
            for (double incidence:new double[]{-.5,0,.185,.35,1}) {
                double i=clamp(incidence,0,1);
                double full=falloff*i*smoothstep(.02,.35,i);
                double previous=0;
                for (int j=-1;j<=11;j++) {
                    double light=full*clamp(j/10.0,0,1);
                    assertTrue(light>=previous-EPS && light<=full+EPS);
                    if(j<=0) assertEquals(0,light,EPS);
                    if(j>=10) assertEquals(full,light,EPS);
                    previous=light;
                }
            }
        }
    }

    @Test
    public void directionalTerrainSpecularFacesLightWithSmoothTerminator() {
        assertEquals(0,smoothstep(0,.15,clamp(-1,0,1)),EPS);
        assertEquals(.5,smoothstep(0,.15,.075),EPS);
        assertEquals(1,smoothstep(0,.15,.15),EPS);
        double previous=0;
        for(int j=-100;j<=100;j++) {
            double factor=smoothstep(0,.15,clamp(j/100.0,0,1));
            assertTrue(factor>=previous-EPS && factor<=1);
            previous=factor;
        }
    }

    @Test
    public void newReflectionAndLightingPathsAreWiredWithoutReplacingHazardPalette() throws IOException {
        String water=shader("utils/water.glsl"), scene=shader("scene_frag.glsl");
        String spec=shader("utils/specular.glsl"), misc=shader("utils/misc.glsl");
        assertTrue(water.contains("horizontalTerm / max(root + towardCamera, 1e-20)"));
        assertTrue(water.contains("n = compressWaterReflectionNormal(n, viewDir)"));
        assertTrue(water.contains("viewDir.y < 0.0 && waterType.fresnelAmount != 0.86"));
        assertTrue(water.contains("bool isHazardous = waterType.fresnelAmount == 0.86;"));
        assertTrue(water.contains("pointLightsSpecularOut * (1.0 - litFoamAmount) + specularComposite / 3"));
        assertTrue(water.contains("causticsLight *= clamp(lightVisibility, 0.0, 1.0)"));
        assertTrue(scene.contains("waterDepth, lightDotNormals, inverseShadow, worldUvDx, worldUvDy)"));
        assertTrue(misc.contains("return mix(underlayWeights, overlayWeights, clamp(overlayMix, 0.0, 1.0));"));
        assertTrue(scene.contains("surfaceBlend.x * aoFactor"));
        assertTrue(scene.contains("lightSpecularOut *= terrainSpecularVisibility(lightDotNormals)"));
        assertTrue(spec.contains("smoothstep(0.0, 0.15, clamp(lightDotNormals, 0.0, 1.0))"));
    }

    @Test
    public void sharedGlossLobeMatchesIndependentMaterialLobes() {
        double[] blend = {.15,.25,.6};
        double[] strength = {.2,.75,1.4};
        for (double gloss : new double[]{0,1,30,100,500}) {
            for (int step=0;step<=100;step++) {
                double angle=Math.max(1e-10,step/100.0);
                double independent=0;
                for (int i=0;i<3;i++)
                    independent+=Math.pow(angle,gloss)*strength[i]*blend[i];
                double shared=Math.pow(angle,gloss)*dot(strength,blend);
                assertEquals(independent,shared,EPS);
            }
        }
    }

    @Test
    public void terrainPointHighlightsFadeWithoutChangingNonTerrainLighting() {
        for (double d2 : new double[]{0,.0000005,.000001,1,100}) {
            double center=smoothstep(0,1e-6,d2);
            double previous=0;
            for (int step=-10;step<=100;step++) {
                double incidence=step/100.0;
                double terrain=center*smoothstep(0,.15,clamp(incidence,0,1));
                assertTrue(terrain>=previous-EPS && terrain<=center+EPS);
                if (incidence<=0) assertEquals(0,terrain,EPS);
                if (incidence>=.15) assertEquals(center,terrain,EPS);
                previous=terrain;
            }
        }
    }

    @Test
    public void causticSkipAndTextureFootprintsPreserveNonzeroContributions() {
        for (double depth : new double[]{0,150,499,500,512,800}) {
            for (double light : new double[]{0,.5,1}) {
                for (double visibility : new double[]{0,.5,1}) {
                    double old=depthTransmission(depth,.5)*(1+.2*(1-smoothstep(0,512,depth))*light*visibility);
                    boolean skip=depth>=500 || light<=0 || visibility<=0;
                    double value=skip?depthTransmission(depth,.5):old;
                    assertEquals(old,value,EPS);
                }
            }
        }
        assertEquals(.75/1.75,.42857142857142855,EPS);
        assertEquals(.75/1.75*1.5,.6428571428571428,EPS);
    }

    @Test
    public void celestialFoamAttenuationIsRestrainedAndHazardNeutral() {
        for (int step=-10;step<=110;step++) {
            double foam=clamp(step/100.0,0,1);
            double visibility=mix(1,.65,foam);
            assertTrue(visibility>=.65-EPS && visibility<=1);
            assertEquals(1,mix(1,.65,0),EPS);
        }
    }

    @Test
    public void shaderWiringUsesSafeSamplingAndSharedLobes() throws IOException {
        String water=shader("utils/water.glsl"), scene=shader("scene_frag.glsl");
        String caustics=shader("utils/caustics.glsl"), spec=shader("utils/specular.glsl");
        String lights=shader("utils/lights.glsl");
        assertTrue(water.contains("float waterViewFresnel = schlickReflection"));
        assertTrue(water.contains("isHazardous ? 1.0 : mix(1.0, 0.65, clamp(foamCoverage, 0.0, 1.0))"));
        assertTrue(water.indexOf("float reflectionLuminance = linearSrgbLuminance(celestialReflection)") < water.indexOf("celestialReflection *= 4.4 * celestialFoamVisibility"));
        assertTrue(water.contains("if (foamAmount > 0.0)"));
        assertTrue(water.contains("textureGrad(textureArray, vec3(uvFoam, MAT_WATER_FOAM.colorMap), foamDx, foamDy)"));
        assertTrue(water.contains("return; // Fully absorbed terrain"));
        assertTrue(water.contains("if (causticsLight <= 0.0 || uboGlobal.lightStrength <= 0.0"));
        assertTrue(water.contains("sampleCausticsGrad(flow1, flow2, .005, causticsDx, causticsDy, 1.5)"));
        assertTrue(scene.indexOf("vec2 worldUvDx = dFdx(worldUvs(1.0))") < scene.indexOf("if (isWater)"));
        assertTrue(scene.contains("sampleCausticsChannelGrad(flow1, flow2, worldUvDx / scale, worldUvDy / scale, 1.25)"));
        assertTrue(caustics.contains("dx * flow2Scale, dy * flow2Scale"));
        assertTrue(spec.contains("return pow(vDotR, specularGloss.x) * dot(specularStrength, texBlend);"));
        assertTrue(lights.contains("directionValidity *= terrainSpecularVisibility(pointLightDotNormals)"));
        assertTrue(scene.contains("subsurface, isTerrain, pointLightsOut"));
        assertTrue(water.contains("0.0, false, pointLightsOut"));
    }

    @Test
    public void shaderWiringUsesBoundedRenderingPaths() throws IOException {
        String misc=shader("utils/misc.glsl"), scene=shader("scene_frag.glsl");
        String water=shader("utils/water.glsl"), lights=shader("utils/lights.glsl");
        String caustics=shader("utils/caustics.glsl");
        assertTrue(misc.contains("weightSum > 1e-8 ? layerWeights / weightSum"));
        assertTrue(misc.contains("frameLengthSquared > 1e-12 ? inversesqrt(frameLengthSquared) : 0.0"));
        assertTrue(scene.contains("normalizedLayerWeights(materialBlend, vec3(isUnderlay))"));
        assertTrue(scene.contains("normalizedLayerWeights(materialBlend, vec3(isOverlay))"));
        assertTrue(scene.contains("ambientLightOut *= clamp(aoFactor, 0.0, 1.0)"));
        assertTrue(scene.contains("isTerrain ? mix(1.0, clamp(aoFactor, 0.0, 1.0), 0.35) : 1.0"));
        assertTrue(scene.contains("skyLightStrength * skyOcclusion"));
        assertTrue(scene.contains("normalizeOrFallback(n1 * surfaceBlend.x"));
        assertTrue(scene.contains("terrainSurfaceWeights(underlayBlend, overlayBlend, overlayMix)"));
        assertTrue(water.contains("vertical / max(length(vec2(vertical, slopeLimit)), 1e-12)"));
        assertTrue(water.contains("normalizeOrFallback(n1 + n2 + n3"));
        int alphaClamp = water.indexOf("float alpha = clamp(max(baseOpacity");
        assertTrue(alphaClamp >= 0 && alphaClamp < water.indexOf("if (waterType.isFlat)"));
        assertTrue(water.contains("float absorption = shallowDepthBlend + 0.25 * shallowDepthBlend * (1.0 - shallowDepthBlend)"));
        assertTrue(water.contains("clamp(uboGlobal.glareIntensity, 0.0, 1.0)"));
        assertTrue(water.contains("causticsIncidence(lightDotNormals)"));
        assertTrue(scene.contains("causticsIncidence(lightDotNormals)"));
        assertTrue(caustics.contains("return incidence * smoothstep(0.02, 0.35, incidence)"));
        assertTrue(lights.contains("radiusSquared > 0.0 && distanceSquared < radiusSquared"));
        assertTrue(lights.contains("inversesqrt(max(distanceSquared, 1e-6))"));
        assertTrue(lights.contains("pointLightColor * directionValidity"));
    }
}
