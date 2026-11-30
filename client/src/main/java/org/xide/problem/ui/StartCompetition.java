package org.xide.problem.ui;

import javax.swing.JLabel;
import javax.swing.JPanel;

public class StartCompetition extends JPanel{

    private static final String TEXT_COMPETITON_START = "";

    private static final String TEXT_COMPETITION_NOT_CONFIGURE = "";

    public StartCompetition(long time){
        text(time);
        button(time);
    }

    private void text(long time){
        JLabel text = new JLabel();

        if(time == 0){
            text.setText(TEXT_COMPETITON_START);
        }else if(time >=1){
            contage();
        }else{
            text.setText(TEXT_COMPETITION_NOT_CONFIGURE);
        }
        add(text);
    }

    private void button(long time){

    }

    private void contage(){

    }
}
