package rs117.hd.tests;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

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

		assertTrue(shader.contains("float shallowDepthBlend = smoothstep(0.0, midColorLevel, max(depth, 0.0));"));
		assertTrue(shader.contains("float deepDepthBlend = smoothstep(midColorLevel, lowestColorLevel, depth);"));
		assertTrue(shader.contains("float depthMultiplier = clamp(1.0 - depth / maxCausticsDepth, 0.0, 1.0);"));
		assertFalse(shader.contains("translateRange(0, midColorLevel, depth)"));
		assertFalse(shader.contains("translateRange(midColorLevel, lowestColorLevel, depth)"));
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
