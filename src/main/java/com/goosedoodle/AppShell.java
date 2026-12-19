package com.goosedoodle;

import com.vaadin.flow.component.page.AppShellConfigurator;
import com.vaadin.flow.component.page.Meta;
import com.vaadin.flow.component.page.Push;
import com.vaadin.flow.component.page.Viewport;

@Push
@Viewport("width=device-width, initial-scale=1.0")
@Meta(name = "description", content = "Draw and guess game for 2-10 players. Make a private or public room, share the code and guess each other's doodles.")
public class AppShell implements AppShellConfigurator {
}
