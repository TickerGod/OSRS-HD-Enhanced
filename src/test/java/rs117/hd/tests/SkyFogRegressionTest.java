package rs117.hd.tests;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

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
		assertTrue(shader.contains("float twilightSunVisibility = skyFogDaylightFactor();"));
		assertTrue(shader.contains("twilightSunVisibility * 0.08"));
		assertTrue(shader.contains("return glow * (1.0 - boundedTransmittance) * sqrt(boundedTransmittance);"));
		assertFalse(shader.contains("return glow * (1.0 - transmittance) * sqrt(transmittance);"));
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
