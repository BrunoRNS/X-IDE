package org.xide.controller.problems;

import org.xide.sockets.annotations.WebSocketController;
import org.xide.sockets.annotations.WebSocketRoute;

@WebSocketController 
public class GetProblems {
    @WebSocketRoute("/problems/state")
    public void getProblems(){

    }
}
