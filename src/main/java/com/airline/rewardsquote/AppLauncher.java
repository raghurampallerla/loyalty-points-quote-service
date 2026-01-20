package com.airline.rewardsquote;

import io.vertx.core.Launcher;

public class AppLauncher {
    public static void main(String[] args) {
        Launcher.main(new String[]{
            "run", 
            "com.airline.rewardsquote.RewardsQuoteVerticle", 
            "-conf", "src/main/resources/config.json"
        });
    }
}
