package rs117.hd.tests;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class WaterShaderRegressionTest {
	@Test
	public void testShorelineFoamClampsMaskBeforeCubicCurve() throws IOException {
		String shader;
		try (InputStream input = getClass().getResourceAsStream("/rs117/hd/utils/water.glsl")) {
			assertTrue("water shader resource must be present", input != null);
			shader = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}

		assertTrue(shader.contains("float foamAmount = smoothstep(0.0, 0.8, clamp(shoreLineMask, 0.0, 0.8)) * 0.8;"));
		assertFalse(shader.contains("float foamAmount = min(shoreLineMask, 0.8);"));
	}

	@Test
	public void testShorelineFoamHasSmoothBoundedEdgeResponse() throws IOException {
		String shader;
		try (InputStream input = getClass().getResourceAsStream("/rs117/hd/utils/water.glsl")) {
			assertTrue("water shader resource must be present", input != null);
			shader = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}

		assertTrue(shader.contains("smoothstep(0.0, 0.8, clamp(shoreLineMask, 0.0, 0.8)) * 0.8"));
		assertFalse(shader.contains("float foamAmount = clamp(shoreLineMask, 0.0, 0.8);"));
	}

	@Test
	public void testShorelineFoamCubicAvoidsUndefinedNegativePowBase() throws IOException {
		String shader;
		try (InputStream input = getClass().getResourceAsStream("/rs117/hd/utils/water.glsl")) {
			assertTrue("water shader resource must be present", input != null);
			shader = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}

		assertTrue(shader.contains("float foamCurve = max(1.0 - (1.0 - foamAmount) / 0.7, 0.0);"));
		assertTrue(shader.contains("foamAmount = clamp(foamCurve * foamCurve * foamCurve, 0.0, 1.0) * waterType.hasFoam;"));
		assertFalse(shader.contains("pow(1.0 - ((1.0 - foamAmount) / 0.7), 3)"));
	}

	@Test
	public void testReferenceFoamCurveIsBoundedAndMonotonic() {
		// CPU reference only: checks the intended real-valued cubic, not GPU rendering.
		double previous = 0.0;
		for (int i = 0; i <= 3000; i++) {
			double mask = -1.0 + i / 1000.0;
			double u = Math.max(0.0, Math.min(0.8, mask)) / 0.8;
			double smoothed = u * u * (3.0 - 2.0 * u) * 0.8;
			double input = 1.0 - (1.0 - smoothed) / 0.7;
			double expected = Math.max(0.0, Math.min(1.0, input * input * input));
			double safe = Math.max(input, 0.0);
			double actual = Math.max(0.0, Math.min(1.0, safe * safe * safe));
			assertTrue(Double.isFinite(actual));
			assertTrue(actual >= 0.0 && actual <= 1.0);
			assertTrue(actual + 1e-12 >= previous);
			assertTrue(Math.abs(actual - expected) < 1e-12);
			previous = actual;
		}
	}

	@Test
	public void testShorelineFoamUsesDerivativeAntialiasing() throws IOException {
		String shader;
		try (InputStream input = getClass().getResourceAsStream("/rs117/hd/utils/water.glsl")) {
			assertTrue("water shader resource must be present", input != null);
			shader = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}

		assertTrue(shader.contains("float shorelineWidth = clamp(fwidth(foamAmount), 1e-4, 0.05);"));
		assertTrue(shader.contains("float shorelineCoverage = smoothstep(0.0, shorelineWidth, foamAmount - 0.3);"));
		assertTrue(shader.contains("foamAmount *= shorelineCoverage;"));
	}

	@Test
	public void testReferenceShorelineCoverageIsBoundedAndMonotonic() {
		double previous = 0.0;
		for (int i = 0; i <= 200; i++) {
			double mask = -0.05 + i * 0.0005;
			double coverage = referenceSmoothstep(0.0, 0.01, mask);
			assertTrue(coverage >= 0.0 && coverage <= 1.0);
			assertTrue(coverage + 1e-12 >= previous);
			previous = coverage;
		}
		assertEquals(0.0, referenceSmoothstep(0.0, 0.01, 0.0), 1e-9);
		assertEquals(0.5, referenceSmoothstep(0.0, 0.01, 0.005), 1e-9);
		assertEquals(1.0, referenceSmoothstep(0.0, 0.01, 0.01), 1e-9);
	}

	@Test
	public void testCausticsOnlyAddLightWhenSurfaceFacesLight() throws IOException {
		String shader;
		try (InputStream input = getClass().getResourceAsStream("/rs117/hd/utils/water.glsl")) {
			assertTrue("water shader resource must be present", input != null);
			shader = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}

		assertTrue(shader.contains("float causticsLight = causticsIncidence(lightDotNormals);"));
		assertTrue(shader.contains("depthMultiplier * causticsLight * uboGlobal.lightStrength"));
		assertFalse(shader.contains("depthMultiplier * lightDotNormals * uboGlobal.lightStrength"));
		assertEquals(0.0, referenceCausticsLight(-0.5), 1e-9);
		assertEquals(0.0, referenceCausticsLight(0.02), 1e-9);
		assertEquals(0.0925, referenceCausticsLight(0.185), 1e-9);
		assertEquals(0.35, referenceCausticsLight(0.35), 1e-9);
		assertEquals(1.0, referenceCausticsLight(1.0), 1e-9);
	}

	private static double referenceCausticsLight(double lightDotNormals) {
		double incidence = Math.max(0.0, Math.min(1.0, lightDotNormals));
		return incidence * referenceSmoothstep(0.02, 0.35, incidence);
	}

	private static double referenceSmoothstep(double edge0, double edge1, double value) {
		double x = Math.max(0.0, Math.min(1.0, (value - edge0) / (edge1 - edge0)));
		return x * x * (3.0 - 2.0 * x);
	}

	@Test
	public void testLitShorelineFoamCompositeIsBounded() throws IOException {
		String shader;
		try (InputStream input = getClass().getResourceAsStream("/rs117/hd/utils/water.glsl")) {
			assertTrue("water shader resource must be present", input != null);
			shader = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}

		assertTrue(shader.contains("float litFoamAmount = clamp(foamAmount * foamColor.r, 0.0, 1.0);"));
		assertFalse(shader.contains("float litFoamAmount = foamAmount * foamColor.r;"));
	}

	@Test
	public void testWaterSpecularUsesViewAngleFresnel() throws IOException {
		String shader;
		try (InputStream input = getClass().getResourceAsStream("/rs117/hd/utils/water.glsl")) {
			assertTrue("water shader resource must be present", input != null);
			shader = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}

		assertTrue(shader.contains("float waterViewFresnel = pow(1.0 - clamp(abs(viewDotNormals), 0.0, 1.0), 5.0);"));
		assertTrue(shader.contains("float waterSpecularViewFactor = mix(0.65, 1.0, waterViewFresnel);"));
		assertTrue(shader.contains("lightSpecularOut *= waterSpecularViewFactor;"));
		assertTrue(shader.contains("pointLightsSpecularOut *= waterSpecularViewFactor;"));
	}

	@Test
	public void testUnderwaterDepthUsesSmoothTransitionsAndBoundedCaustics() throws IOException {
		String shader;
		try (InputStream input = getClass().getResourceAsStream("/rs117/hd/utils/water.glsl")) {
			assertTrue("water shader resource must be present", input != null);
			shader = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}

		assertTrue(shader.contains("float boundedDepth = max(depth, 0.0);") && shader.contains("float shallowDepthBlend = smoothstep(0.0, midColorLevel, boundedDepth);"));
		assertTrue(shader.contains("float deepDepthBlend = smoothstep(midColorLevel, lowestColorLevel, boundedDepth);"));
		assertTrue(shader.contains("float depthMultiplier = 1.0 - smoothstep(0.0, maxCausticsDepth, boundedDepth);"));
		assertFalse(shader.contains("translateRange(0, midColorLevel, depth)"));
		assertFalse(shader.contains("translateRange(midColorLevel, lowestColorLevel, depth)"));
	}

	@Test
	public void testUnderwaterDepthReferenceHandlesNegativeAndShallowDepth() {
		assertEquals(0.0, referenceUnderwaterDepthBlend(-25.0), 1e-9);
		assertEquals(0.0, referenceUnderwaterDepthBlend(0.0), 1e-9);
		assertEquals(0.5, referenceUnderwaterDepthBlend(75.0), 1e-9);
	}

	@Test
	public void testUnderwaterDepthReferenceHandlesMidAndDeepWater() {
		assertEquals(1.0, referenceUnderwaterDepthBlend(150.0), 1e-9);
		assertEquals(0.5, referenceUnderwaterDepthBlend(325.0), 1e-9);
		assertEquals(0.0, referenceUnderwaterDepthBlend(500.0), 1e-9);
		assertEquals(0.0, referenceUnderwaterDepthBlend(800.0), 1e-9);
	}

	private static double referenceUnderwaterDepthBlend(double depth) {
		double boundedDepth = Math.max(depth, 0.0);
		if (boundedDepth < 150.0) {
			return smoothstep(0.0, 150.0, boundedDepth);
		}
		if (boundedDepth < 500.0) {
			return 1.0 - smoothstep(150.0, 500.0, boundedDepth);
		}
		return 0.0;
	}

	private static double smoothstep(double edge0, double edge1, double value) {
		double x = Math.max(0.0, Math.min(1.0, (value - edge0) / (edge1 - edge0)));
		return x * x * (3.0 - 2.0 * x);
	}

	@Test
	public void testWaterReflectionUsesSchlickFresnelCurve() throws IOException {
		String shader;
		try (InputStream input = getClass().getResourceAsStream("/rs117/hd/utils/water.glsl")) {
			assertTrue("water shader resource must be present", input != null);
			shader = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}

		assertTrue(shader.contains("float schlickReflection = fresnel * fresnel * fresnel * fresnel * fresnel;"));
		assertTrue(shader.contains("mix(baseOpacity, 1.0, schlickReflection * 1.2)"));
		assertFalse(shader.contains("mix(baseOpacity, 1.0, fresnel * 1.2)"));
	}

	@Test
	public void testCausticsFadeSmoothlyWithNonNegativeWaterDepth() throws IOException {
		String shader;
		try (InputStream input = getClass().getResourceAsStream("/rs117/hd/utils/water.glsl")) {
			assertTrue("water shader resource must be present", input != null);
			shader = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}

		assertTrue(shader.contains("float boundedDepth = max(depth, 0.0);"));
		assertTrue(shader.contains("float depthMultiplier = 1.0 - smoothstep(0.0, maxCausticsDepth, boundedDepth);"));
		assertFalse(shader.contains("1.0 - depth / maxCausticsDepth"));
	}


	@Test
	public void testWaterReflectionUsesAbsoluteViewAngleForSchlickFresnel() throws IOException {
		String shader;
		try (InputStream input = getClass().getResourceAsStream("/rs117/hd/utils/water.glsl")) {
			assertTrue("water shader resource must be present", input != null);
			shader = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}
		assertTrue(shader.contains("float fresnel = 1.0 - clamp(abs(viewDotNormals), 0.0, 1.0);"));
		assertFalse(shader.contains("float fresnel = 1.0 - clamp(viewDotNormals, 0.0, 1.0);"));
	}

	@Test
	public void testSchlickReflectionReferenceIsSymmetricAndMonotonic() {
		assertEquals(schlickReflection(0.75, 1.0), schlickReflection(0.75, -1.0), 1e-12);
		assertEquals(0.75, schlickReflection(0.75, 1.0), 1e-12);
		assertEquals(1.0, schlickReflection(0.75, 0.0), 1e-12);
		double previous = 0.75;
		for (int i = 1; i <= 100; i++) {
			double cosine = 1.0 - i / 100.0;
			double reflection = schlickReflection(0.75, cosine);
			assertTrue(Double.isFinite(reflection));
			assertTrue(reflection >= previous - 1e-12);
			assertTrue(reflection >= 0.75 && reflection <= 1.0);
			previous = reflection;
		}
	}

	private static double schlickReflection(double baseOpacity, double viewDot) {
		double cosine = Math.max(0.0, Math.min(1.0, Math.abs(viewDot)));
		double fresnel = 1.0 - cosine;
		double f2 = fresnel * fresnel;
		double schlick = f2 * f2 * fresnel;
		double reflectionAmount = Math.max(0.0, Math.min(1.0, schlick * 1.2));
		return Math.max(0.0, Math.min(1.0, baseOpacity + (1.0 - baseOpacity) * reflectionAmount));
	}

	@Test
	public void testFresnelUsesConfiguredWaterTypeOpacity() throws IOException {
		String shader;
		try (InputStream input = getClass().getResourceAsStream("/rs117/hd/utils/water.glsl")) {
			assertTrue("water shader resource must be present", input != null);
			shader = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}

		assertTrue(
			"Fresnel baseline should come from the selected water type",
			shader.contains("float baseOpacity = clamp(waterType.baseOpacity, 0.0, 1.0);")
		);
		assertFalse(
			"Fresnel baseline must not silently override authored water opacity",
			shader.contains("float baseOpacity = 0.4;")
		);
	}
}
