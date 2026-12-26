package rs117.hd.utils.jobs;

import org.junit.Test;

public class JobSystemDeadlockTest {
	@Test
	public void stopPluginOnDeadlockIsSafeWithoutPlugin() {
		JobSystem jobSystem = new JobSystem();
		jobSystem.stopPluginOnDeadlock();
	}
}
