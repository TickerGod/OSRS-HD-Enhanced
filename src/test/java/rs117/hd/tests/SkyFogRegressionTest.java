package rs117.hd.tests;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SkyFogRegressionTest {
	@Test
	public void testSunScatteringFadesWithTwilightVisibility() throws IOException {
		String shader;
		try (InputStream input = getClass().getResourceAsStream("/rs117/hd/utils/sky_fog.glsl")) {
			assertTrue("sky fog shader resource must be present", input != null);
			shader = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}

		assertTrue(shader.contains("float boundedTransmittance = clamp(transmittance, 0.0, 1.0);"));
		assertTrue("Twilight visibility must remain clamped", shader.contains("float twilightSunVisibility = clamp(skyFogDaylightFactor(), 0.0, 1.0);"));
		assertFalse("Twilight visibility must not bypass the clamp", shader.contains("float twilightSunVisibility = skyFogDaylightFactor();"));
		assertTrue(shader.contains("twilightSunVisibility * 0.08"));
		assertTrue(shader.contains("return glow * (1.0 - boundedTransmittance) * sqrt(boundedTransmittance);"));
		assertFalse(shader.contains("return glow * (1.0 - transmittance) * sqrt(transmittance);"));
	}

	@Test
	public void testMoonlightScatteringUsesBoundedVisibilityAndIllumination() throws IOException {
		String shader;
		try (InputStream input = getClass().getResourceAsStream("/rs117/hd/utils/sky_fog.glsl")) {
			assertTrue("sky fog shader resource must be present", input != null);
			shader = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}

		assertTrue(shader.contains("float twilightSunVisibility = clamp(skyFogDaylightFactor(), 0.0, 1.0);"));
		assertTrue(shader.contains("float moonVisibility = clamp(uboSky.moonVisibility, 0.0, 1.0);"));
		assertTrue(shader.contains("float moonIllumination = clamp(uboSky.moonIllumination, 0.0, 1.0);"));
		assertTrue(shader.contains("moonIllumination * moonVisibility * 0.003"));
		assertFalse(shader.contains("uboSky.moonIllumination * uboSky.moonVisibility * 0.003"));
	}

	@Test
	public void testForwardScatteringUsesNarrowerNormalizedSunAndMoonLobes() throws IOException {
		String shader;
		try (InputStream input = getClass().getResourceAsStream("/rs117/hd/utils/sky_fog.glsl")) {
			assertTrue("sky fog shader resource must be present", input != null);
			shader = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}

		assertTrue(shader.contains("const float anisotropy = 0.87;"));
		assertTrue(shader.contains("clamp(lightDot, -1.0, 1.0)"));
		assertTrue(shader.contains("max(denominator * sqrt(denominator), 1e-5)"));
	}

	@Test
	public void testForwardScatteringReferenceIsFiniteAndPeaksOnAxis() {
		double onAxis = referenceForwardScatter(1.0, 0.87);
		double quarterTurn = referenceForwardScatter(0.0, 0.87);
		double opposite = referenceForwardScatter(-1.0, 0.87);

		assertEquals(1.0, onAxis, 1e-9);
		assertTrue(quarterTurn > 0.0 && quarterTurn < onAxis);
		assertTrue(opposite > 0.0 && opposite < quarterTurn);
		assertTrue(Double.isFinite(onAxis));
		assertTrue(Double.isFinite(quarterTurn));
		assertTrue(Double.isFinite(opposite));
	}

	private static double referenceForwardScatter(double lightDot, double anisotropy) {
		double g = Math.max(-1.0, Math.min(1.0, anisotropy));
		double denominator = 1.0 + g * g - 2.0 * g * Math.max(-1.0, Math.min(1.0, lightDot));
		return Math.pow(1.0 - g, 3.0) / Math.max(denominator * Math.sqrt(denominator), 1e-5);
	}

	@Test
	public void testFogTransmittanceBoundsDensityAndOutput() throws IOException {
		String shader;
		try (InputStream input = getClass().getResourceAsStream("/rs117/hd/utils/sky_fog.glsl")) {
			assertTrue("sky fog shader resource must be present", input != null);
			shader = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}

		assertTrue(shader.contains("float fogDensity = max(uboSky.fogDensity, 0.0);"));
		assertTrue(shader.contains("float visibility = clamp(uboSky.visibility, 0.0, 1.0);"));
		assertTrue(shader.contains("return clamp(visibility * mix(1.0, daytimeTransmittance, skyFogDaylightFactor()), 0.0, 1.0);"));
		assertFalse(shader.contains("exp(-uboSky.fogDensity * pathLength)"));
	}
}
