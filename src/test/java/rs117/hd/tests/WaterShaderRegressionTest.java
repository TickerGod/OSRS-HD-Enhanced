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
