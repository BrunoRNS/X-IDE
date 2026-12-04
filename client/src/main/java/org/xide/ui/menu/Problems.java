package org.xide.ui.menu;

import java.awt.BorderLayout;

import javax.swing.JPanel;

import org.xide.client.sockets.WebSocketClient;
import org.xide.problem.ui.StartCompetition;

/**
 * Problems tab panel of the main exam frame. Shows the competition countdown and asks the
 * server how long is left until the competition starts.
 *
 * @since v1.1.0
 * @author LuisOtavio13
 */
public final class Problems extends JPanel {

	private static final long serialVersionUID = 1L;

	public Problems() {
		super(new BorderLayout());

		add(new StartCompetition(), BorderLayout.CENTER);

		try {
			WebSocketClient.getInstance().sendRequest("/competition/time-to-start", (String) null);
			WebSocketClient.getInstance().sendRequest("/competition/time-to-end", (String) null);
		}
		catch (Exception e) {
			e.printStackTrace();
		}
	}

}
