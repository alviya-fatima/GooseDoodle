package com.goosedoodle;

import com.vaadin.flow.component.ClientCallable;
import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;

@Route("")
@PageTitle("GooseDoodle - draw & guess party game")
public class GameView extends Div {
    private final transient GameHub hub;
    private final transient UI ui;
    private final transient GameHub.Session session;

    public GameView(GameHub hub) {
        this.hub = hub;
        this.ui = UI.getCurrent();
        this.session = hub.newSession(this);
        getElement().setProperty("innerHTML", Markup.HTML);
        getElement().executeJs(ClientScripts.JS);
        addDetachListener(event -> hub.submit(() -> hub.handleClose(session)));
    }

    @ClientCallable
    public void handle(String raw) {
        hub.submit(() -> hub.onMessage(session, raw));
    }

    void sendToClient(String json) {
        if (ui == null || ui.isClosing()) return;
        try {
            ui.access(() -> getElement().executeJs("window.GD && window.GD.receive($0)", json));
        } catch (Exception ignored) {
        }
    }
}
