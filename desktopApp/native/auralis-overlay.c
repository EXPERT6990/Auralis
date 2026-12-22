#include <cairo.h>
#include <gio/gio.h>
#include <gtk/gtk.h>
#include <gtk4-layer-shell.h>
#include <locale.h>
#include <math.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

typedef struct {
    double r;
    double g;
    double b;
    double glow;
    double target_energy;
    double energy;
    gboolean playing;
    gboolean edge_top;
    gboolean edge_bottom;
    gboolean edge_left;
    gboolean edge_right;
    int color_theme;
    gboolean dirty;
    gint64 start_us;
    GtkWidget *drawing_area;
    GtkApplication *app;
    GString *line_buf;
} OverlayState;

static GtkApplication *g_app = NULL;

static void on_unix_signal(int sig) {
    (void)sig;
    if (g_app != NULL) {
        g_application_quit(G_APPLICATION(g_app));
    }
}

static void apply_empty_input_region(GtkWidget *widget) {
    GtkNative *native = gtk_widget_get_native(widget);
    if (native == NULL) {
        return;
    }
    GdkSurface *surface = gtk_native_get_surface(native);
    if (surface == NULL) {
        return;
    }
    cairo_region_t *empty = cairo_region_create();
    gdk_surface_set_input_region(surface, empty);
    cairo_region_destroy(empty);
}

static void on_map(GtkWidget *widget, gpointer user_data) {
    (void)user_data;
    apply_empty_input_region(widget);
}

static void on_resize(GtkDrawingArea *area, int width, int height, gpointer user_data) {
    (void)width;
    (void)height;
    (void)user_data;
    apply_empty_input_region(GTK_WIDGET(area));
}

static void draw_edge_gradient(
    cairo_t *cr,
    double x0,
    double y0,
    double x1,
    double y1,
    double rx,
    double ry,
    double rw,
    double rh,
    double r,
    double g,
    double b,
    double alpha
) {
    cairo_pattern_t *pat = cairo_pattern_create_linear(x0, y0, x1, y1);
    cairo_pattern_add_color_stop_rgba(pat, 0.0, r, g, b, alpha);
    cairo_pattern_add_color_stop_rgba(pat, 1.0, r, g, b, 0.0);
    cairo_set_source(cr, pat);
    cairo_rectangle(cr, rx, ry, rw, rh);
    cairo_fill(cr);
    cairo_pattern_destroy(pat);
}

static void google_color_at(double phase, double *r, double *g, double *b) {
    /* Cyclic Google palette: Blue (#4285F4), Red (#EA4335), Yellow (#FBBC05), Green (#34A853). */
    static const double palette[4][3] = {
        {0.259, 0.522, 0.957},
        {0.918, 0.263, 0.208},
        {0.984, 0.737, 0.020},
        {0.204, 0.659, 0.325},
    };
    double p = fmod(phase, 1.0);
    if (p < 0.0) p += 1.0;
    double scaled = p * 4.0;
    int i0 = ((int)floor(scaled)) % 4;
    int i1 = (i0 + 1) % 4;
    double t = scaled - floor(scaled);
    double s = t * t * (3.0 - 2.0 * t);
    *r = palette[i0][0] + (palette[i1][0] - palette[i0][0]) * s;
    *g = palette[i0][1] + (palette[i1][1] - palette[i0][1]) * s;
    *b = palette[i0][2] + (palette[i1][2] - palette[i0][2]) * s;
}

static void draw_google_edge_gradient(
    cairo_t *cr,
    double fade_x0,
    double fade_y0,
    double fade_x1,
    double fade_y1,
    double span_x0,
    double span_y0,
    double span_x1,
    double span_y1,
    double rx,
    double ry,
    double rw,
    double rh,
    double phase,
    double alpha
) {
    cairo_pattern_t *rainbow = cairo_pattern_create_linear(span_x0, span_y0, span_x1, span_y1);
    const int stops = 8;
    for (int i = 0; i <= stops; i++) {
        double pos = (double)i / (double)stops;
        double rr = 0.0, gg = 0.0, bb = 0.0;
        google_color_at(phase + pos * 0.5, &rr, &gg, &bb);
        cairo_pattern_add_color_stop_rgba(rainbow, pos, rr, gg, bb, 1.0);
    }

    cairo_pattern_t *mask = cairo_pattern_create_linear(fade_x0, fade_y0, fade_x1, fade_y1);
    cairo_pattern_add_color_stop_rgba(mask, 0.0, 1.0, 1.0, 1.0, alpha);
    cairo_pattern_add_color_stop_rgba(mask, 1.0, 1.0, 1.0, 1.0, 0.0);

    cairo_save(cr);
    cairo_rectangle(cr, rx, ry, rw, rh);
    cairo_clip(cr);
    cairo_set_source(cr, rainbow);
    cairo_mask(cr, mask);
    cairo_restore(cr);

    cairo_pattern_destroy(mask);
    cairo_pattern_destroy(rainbow);
}

static void on_draw(GtkDrawingArea *area, cairo_t *cr, int width, int height, gpointer user_data) {
    (void)area;
    OverlayState *st = (OverlayState *)user_data;

    /* Always clear to fully transparent (never leave black artifacts). */
    cairo_save(cr);
    cairo_set_operator(cr, CAIRO_OPERATOR_SOURCE);
    cairo_set_source_rgba(cr, 0.0, 0.0, 0.0, 0.0);
    cairo_paint(cr);
    cairo_restore(cr);

    if (width <= 0 || height <= 0) {
        return;
    }

    if (!st->edge_top && !st->edge_bottom && !st->edge_left && !st->edge_right) {
        return;
    }

    double t = (double)(g_get_monotonic_time() - st->start_us) / 1000000.0;
    double base_energy = st->playing ? st->energy : 0.0;
    double pulse = (sin(t * 2.1) * 0.5 + 0.5) * 0.22 * base_energy;
    double e = base_energy + pulse;
    if (e < 0.0) e = 0.0;
    if (e > 1.3) e = 1.3;

    double glow = st->glow;
    if (glow < 0.2) glow = 0.2;
    if (glow > 1.6) glow = 1.6;

    double alpha = (st->color_theme == 1 ? 0.24 + e * 0.52 : 0.14 + e * 0.55) * glow;
    if (alpha > 0.85) alpha = 0.85;
    if (alpha <= 0.002) {
        return;
    }

    double w = (double)width;
    double h = (double)height;
    double min_dim = w < h ? w : h;
    double thickness = min_dim * (0.045 + e * 0.085);
    double rainbow_phase = t * 0.14;

    cairo_set_operator(cr, CAIRO_OPERATOR_OVER);
    if (st->color_theme == 1) {
        /* Seamless perimeter rainbow: each edge sweeps 0.5 of the cycle so all 4 corners match. */
        if (st->edge_top) {
            draw_google_edge_gradient(cr, 0.0, 0.0, 0.0, thickness, 0.0, 0.0, w, 0.0, 0.0, 0.0, w, thickness, rainbow_phase, alpha);
        }
        if (st->edge_right) {
            draw_google_edge_gradient(cr, w, 0.0, w - thickness, 0.0, w, 0.0, w, h, w - thickness, 0.0, thickness, h, rainbow_phase + 0.5, alpha);
        }
        if (st->edge_bottom) {
            draw_google_edge_gradient(cr, 0.0, h, 0.0, h - thickness, w, h, 0.0, h, 0.0, h - thickness, w, thickness, rainbow_phase, alpha);
        }
        if (st->edge_left) {
            draw_google_edge_gradient(cr, 0.0, 0.0, thickness, 0.0, 0.0, h, 0.0, 0.0, 0.0, 0.0, thickness, h, rainbow_phase + 0.5, alpha);
        }
    } else {
        if (st->edge_top) {
            draw_edge_gradient(cr, 0.0, 0.0, 0.0, thickness, 0.0, 0.0, w, thickness, st->r, st->g, st->b, alpha);
        }
        if (st->edge_bottom) {
            draw_edge_gradient(cr, 0.0, h, 0.0, h - thickness, 0.0, h - thickness, w, thickness, st->r, st->g, st->b, alpha);
        }
        if (st->edge_left) {
            draw_edge_gradient(cr, 0.0, 0.0, thickness, 0.0, 0.0, 0.0, thickness, h, st->r, st->g, st->b, alpha);
        }
        if (st->edge_right) {
            draw_edge_gradient(cr, w, 0.0, w - thickness, 0.0, w - thickness, 0.0, thickness, h, st->r, st->g, st->b, alpha);
        }
    }
}

static gboolean on_tick(gpointer user_data) {
    OverlayState *st = (OverlayState *)user_data;
    double target = st->playing ? st->target_energy : 0.0;
    double coeff = target > st->energy ? 0.45 : 0.14;
    st->energy += (target - st->energy) * coeff;

    gboolean any_edge = st->edge_top || st->edge_bottom || st->edge_left || st->edge_right;
    if (st->dirty || (any_edge && (st->playing || st->color_theme == 1)) || st->energy > 0.003) {
        if (st->drawing_area != NULL) {
            gtk_widget_queue_draw(st->drawing_area);
        }
        st->dirty = FALSE;
    }
    return G_SOURCE_CONTINUE;
}

static void handle_command_line(OverlayState *st, const char *line) {
    if (strcmp(line, "quit") == 0) {
        if (st->app != NULL) {
            g_application_quit(G_APPLICATION(st->app));
        }
        return;
    }
    double r = 0.0, g = 0.0, b = 0.0, glow = 1.0, energy = 0.0;
    int playing = 0, top = 1, bottom = 1, left = 1, right = 1, theme = 0;
    int matched = sscanf(
        line,
        "state %lf %lf %lf %lf %lf %d %d %d %d %d %d",
        &r, &g, &b, &glow, &energy, &playing, &top, &bottom, &left, &right, &theme
    );
    if (matched >= 10) {
        if (!isfinite(r) || !isfinite(g) || !isfinite(b) || !isfinite(glow) || !isfinite(energy)) {
            return;
        }
        st->r = CLAMP(r, 0.0, 1.0);
        st->g = CLAMP(g, 0.0, 1.0);
        st->b = CLAMP(b, 0.0, 1.0);
        st->glow = CLAMP(glow, 0.1, 2.5);
        st->target_energy = CLAMP(energy, 0.0, 1.0);
        st->playing = playing != 0;
        st->edge_top = top != 0;
        st->edge_bottom = bottom != 0;
        st->edge_left = left != 0;
        st->edge_right = right != 0;
        st->color_theme = (matched >= 11 && theme == 1) ? 1 : 0;
        st->dirty = TRUE;
    }
}

static gboolean on_stdin_ready(GIOChannel *channel, GIOCondition condition, gpointer user_data) {
    OverlayState *st = (OverlayState *)user_data;
    if (condition & (G_IO_HUP | G_IO_ERR | G_IO_NVAL)) {
        if (st->app != NULL) {
            g_application_quit(G_APPLICATION(st->app));
        }
        return G_SOURCE_REMOVE;
    }

    char buf[512];
    gsize bytes_read = 0;
    GError *err = NULL;
    GIOStatus status = g_io_channel_read_chars(channel, buf, sizeof(buf), &bytes_read, &err);
    if (err != NULL) {
        g_error_free(err);
    }
    if (status == G_IO_STATUS_AGAIN) {
        return G_SOURCE_CONTINUE;
    }
    if (status == G_IO_STATUS_EOF || bytes_read == 0) {
        if (st->app != NULL) {
            g_application_quit(G_APPLICATION(st->app));
        }
        return G_SOURCE_REMOVE;
    }

    g_string_append_len(st->line_buf, buf, (gssize)bytes_read);
    char *newline = NULL;
    while ((newline = strchr(st->line_buf->str, '\n')) != NULL) {
        gsize len = (gsize)(newline - st->line_buf->str);
        if (len > 0 && st->line_buf->str[len - 1] == '\r') {
            st->line_buf->str[len - 1] = '\0';
        } else {
            *newline = '\0';
        }
        handle_command_line(st, st->line_buf->str);
        g_string_erase(st->line_buf, 0, (gssize)(len + 1));
    }
    return G_SOURCE_CONTINUE;
}

static void on_activate(GtkApplication *app, gpointer user_data) {
    OverlayState *st = (OverlayState *)user_data;
    st->app = app;

    if (!gtk_layer_is_supported()) {
        fprintf(stderr, "auralis-overlay: compositor does not support wlr-layer-shell\n");
        g_application_quit(G_APPLICATION(app));
        return;
    }

    GtkCssProvider *css = gtk_css_provider_new();
    gtk_css_provider_load_from_string(
        css,
        "window, drawingarea { background: transparent; background-color: rgba(0, 0, 0, 0); box-shadow: none; }"
    );
    gtk_style_context_add_provider_for_display(
        gdk_display_get_default(),
        GTK_STYLE_PROVIDER(css),
        GTK_STYLE_PROVIDER_PRIORITY_APPLICATION
    );
    g_object_unref(css);

    GtkWidget *window = gtk_application_window_new(app);
    gtk_window_set_title(GTK_WINDOW(window), "Auralis Fluid Edge Overlay");
    gtk_window_set_decorated(GTK_WINDOW(window), FALSE);
    /* Keep resizable=TRUE so wlr-layer-shell stretches the surface across all 4 anchored edges. */
    gtk_widget_set_can_focus(window, FALSE);
    gtk_widget_set_can_target(window, FALSE);

    gtk_layer_init_for_window(GTK_WINDOW(window));
    gtk_layer_set_namespace(GTK_WINDOW(window), "auralis-fluid-edge");
    gtk_layer_set_layer(GTK_WINDOW(window), GTK_LAYER_SHELL_LAYER_OVERLAY);
    gtk_layer_set_anchor(GTK_WINDOW(window), GTK_LAYER_SHELL_EDGE_TOP, TRUE);
    gtk_layer_set_anchor(GTK_WINDOW(window), GTK_LAYER_SHELL_EDGE_BOTTOM, TRUE);
    gtk_layer_set_anchor(GTK_WINDOW(window), GTK_LAYER_SHELL_EDGE_LEFT, TRUE);
    gtk_layer_set_anchor(GTK_WINDOW(window), GTK_LAYER_SHELL_EDGE_RIGHT, TRUE);
    gtk_layer_set_exclusive_zone(GTK_WINDOW(window), -1);
    gtk_layer_set_keyboard_mode(GTK_WINDOW(window), GTK_LAYER_SHELL_KEYBOARD_MODE_NONE);

    /* Ensure the initial surface buffer matches the primary monitor immediately. */
    GdkDisplay *display = gdk_display_get_default();
    if (display != NULL) {
        GListModel *monitors = gdk_display_get_monitors(display);
        if (monitors != NULL && g_list_model_get_n_items(monitors) > 0) {
            GdkMonitor *mon = GDK_MONITOR(g_list_model_get_item(monitors, 0));
            if (mon != NULL) {
                GdkRectangle geom;
                gdk_monitor_get_geometry(mon, &geom);
                gtk_layer_set_monitor(GTK_WINDOW(window), mon);
                if (geom.width > 0 && geom.height > 0) {
                    gtk_window_set_default_size(GTK_WINDOW(window), geom.width, geom.height);
                }
                g_object_unref(mon);
            }
        }
    }

    GtkWidget *area = gtk_drawing_area_new();
    gtk_widget_set_hexpand(area, TRUE);
    gtk_widget_set_vexpand(area, TRUE);
    gtk_widget_set_can_focus(area, FALSE);
    gtk_widget_set_can_target(area, FALSE);
    gtk_drawing_area_set_draw_func(GTK_DRAWING_AREA(area), on_draw, st, NULL);
    g_signal_connect(area, "resize", G_CALLBACK(on_resize), st);
    g_signal_connect(window, "map", G_CALLBACK(on_map), st);

    gtk_window_set_child(GTK_WINDOW(window), area);
    st->drawing_area = area;

    gtk_window_present(GTK_WINDOW(window));
    apply_empty_input_region(window);

    g_timeout_add(16, on_tick, st);
}

int main(int argc, char **argv) {
    setlocale(LC_NUMERIC, "C");
    /* Force native Wayland even when launched from JVM/XWayland processes that set GDK_BACKEND=x11. */
    if (g_getenv("WAYLAND_DISPLAY") != NULL && g_getenv("WAYLAND_DISPLAY")[0] != '\0') {
        g_setenv("GDK_BACKEND", "wayland", TRUE);
    }
    /* Use Cairo renderer so GTK4 avoids a 1x1 Vulkan dummy dmabuf hang on wlr-layer-shell
     * and stays lightweight next to the app's wgpu context. */
    g_setenv("GSK_RENDERER", "cairo", TRUE);

    OverlayState st;
    memset(&st, 0, sizeof(st));
    st.r = 0.008;
    st.g = 0.28;
    st.b = 1.0;
    st.glow = 1.05;
    st.target_energy = 0.0;
    st.energy = 0.0;
    st.playing = FALSE;
    st.edge_top = TRUE;
    st.edge_bottom = TRUE;
    st.edge_left = TRUE;
    st.edge_right = TRUE;
    st.dirty = TRUE;
    st.start_us = g_get_monotonic_time();
    st.line_buf = g_string_new("");

    GtkApplication *app = gtk_application_new("dev.auralis.overlay", G_APPLICATION_NON_UNIQUE);
    g_app = app;
    signal(SIGTERM, on_unix_signal);
    signal(SIGINT, on_unix_signal);

    GIOChannel *stdin_ch = g_io_channel_unix_new(fileno(stdin));
    g_io_channel_set_encoding(stdin_ch, NULL, NULL);
    g_io_channel_set_flags(stdin_ch, G_IO_FLAG_NONBLOCK, NULL);
    g_io_add_watch(stdin_ch, G_IO_IN | G_IO_HUP | G_IO_ERR | G_IO_NVAL, on_stdin_ready, &st);

    g_signal_connect(app, "activate", G_CALLBACK(on_activate), &st);
    int status = g_application_run(G_APPLICATION(app), argc, argv);

    g_io_channel_unref(stdin_ch);
    g_string_free(st.line_buf, TRUE);
    g_object_unref(app);
    return status;
}
