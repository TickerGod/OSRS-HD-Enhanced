package rs117.hd.tests;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class LightingShaderRegressionTest {
	@Test
	public void testThinSheetTransmissionUsesSmoothBoundedBacklighting() throws IOException {
		String shader;
		try (InputStream input = getClass().getResourceAsStream("/rs117/hd/utils/lights.glsl")) {
			assertTrue("lighting shader resource must be present", input != null);
			shader = new String(input.readAllBytes(), StandardCharsets.UTF_8);
		}

		assertTrue(shader.contains("float backlight = smoothstep(0.0, 0.35, -incidence);"));
		assertTrue(shader.contains("float viewFactor = clamp(viewTowardLight, 0.0, 1.0);"));
		assertTrue(shader.contains("float materialTransmission = clamp(subsurface, 0.0, 1.0);"));
		assertTrue(shader.contains("return clamp(backlight * materialTransmission * 1.5 * viewFactor, 0.0, 1.0);"));
		assertFalse(shader.contains("return -incidence * subsurface * 1.5 * max(viewTowardLight, 0.0);"));
	}

	@Test
	public void testReferenceThinSheetTransmissionIsBoundedAndSmooth() {
		assertEquals(0.0, referenceTransmission(0.0, 1.0, 1.0), 1e-9);
		assertEquals(0.0, referenceTransmission(-0.0, 1.0, 1.0), 1e-9);
		assertEquals(0.75, referenceTransmission(-0.175, 1.0, 1.0), 1e-9);
		assertEquals(1.0, referenceTransmission(-0.35, 1.0, 1.0), 1e-9);
		assertEquals(1.0, referenceTransmission(-1.0, 2.0, 2.0), 1e-9);

		double previous = 0.0;
		for (int i = 0; i <= 100; i++) {
			double incidence = -i / 100.0;
			double transmission = referenceTransmission(incidence, 1.0, 1.0);
			assertTrue(Double.isFinite(transmission));
			assertTrue(transmission >= 0.0 && transmission <= 1.0);
			assertTrue(transmission + 1e-12 >= previous);
			previous = transmission;
		}
	}

	private static double referenceTransmission(double incidence, double viewTowardLight, double subsurface) {
		if (subsurface <= 0.0)
			return 0.0;
		double backlight = smoothstep(0.0, 0.35, -incidence);
		double viewFactor = Math.max(0.0, Math.min(1.0, viewTowardLight));
		double materialTransmission = Math.max(0.0, Math.min(1.0, subsurface));
		return Math.max(0.0, Math.min(1.0, backlight * materialTransmission * 1.5 * viewFactor));
	}

	private static double smoothstep(double edge0, double edge1, double value) {
		double x = Math.max(0.0, Math.min(1.0, (value - edge0) / (edge1 - edge0)));
		return x * x * (3.0 - 2.0 * x);
	}
}
