package org.xide.ui.menu;

import java.awt.BorderLayout;
import java.util.logging.Level;
import java.util.logging.Logger;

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

	private static final Logger logger = Logger.getLogger(Problems.class.getName());

	public Problems() {
		super(new BorderLayout());

		add(new StartCompetition(), BorderLayout.CENTER);

		try {
			WebSocketClient.getInstance().sendRequest("/competition/time-to-start", "");
			WebSocketClient.getInstance().sendRequest("/competition/time-to-end", "");
		}
		catch (Exception e) {
			logger.log(Level.SEVERE, "Error occurred while sending WebSocket requests: {0}", e.getMessage());
		}
	}

}
