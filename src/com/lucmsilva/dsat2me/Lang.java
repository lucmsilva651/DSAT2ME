package com.lucmsilva.dsat2me;

/** UI strings. Portuguese first, English second. */
public final class Lang {
    public static final int PT = 0;
    public static final int EN = 1;
    public static int current = PT;

    public static final int MENU = 0, EXIT = 1, BACK = 2, SELECT = 3,
        PRODUCT = 4, HOME = 5, REFRESH = 6, PROXY_IP = 7, ABOUT = 8,
        LANGUAGE = 9, LOADING = 10, ERROR = 11, YES = 12, NO = 13,
        EXIT_Q = 14, CONN_FAILED = 15, TYPE_IP = 16, PC_PROXY = 17,
        DOT_ERASE = 18, CONNECT = 19, NO_PROXY = 20,
        VIEWER = 21, IMAGERY = 22, BOUNDARIES = 23, AUTHOR = 24,
        LICENSE = 25, ARROWS_PAN = 26, ZOOM_KEYS = 27, HOME_KEYS = 28,
        ANY_KEY = 29, SCROLL = 30, PROXY_KEY = 31, NO_PROXY_SET = 32,
        TRYING = 33, NO_TILES = 34;

    private static final String[][] S = {
        {"Menu", "Menu"},
        {"Sair", "Exit"},
        {"Voltar", "Back"},
        {"Selecionar", "Select"},
        {"Produto", "Product"},
        {"Inicio", "Home"},
        {"Atualizar", "Refresh"},
        {"IP do proxy", "Proxy IP"},
        {"Sobre", "About"},
        {"Idioma", "Language"},
        {"Carregando...", "Loading..."},
        {"Erro", "Error"},
        {"Sim", "Yes"},
        {"Nao", "No"},
        {"Sair do DSAT2ME?", "Exit DSAT2ME?"},
        {"Falha na conexao", "Connection failed"},
        {"Digite o IP do PC", "Type the IP of the"},
        {"que roda o proxy:", "PC running the proxy:"},
        {"*: PONTO  ESQ: APAGA", "*: DOT  LEFT: ERASE"},
        {"#: CONECTAR", "#: CONNECT"},
        {"Sem proxy? Leia o", "No proxy? Read"},
        {"Visualizador GOES-19.", "GOES-19 viewer."},
        {"Imagens: DSAT /", "Imagery: DSAT /"},
        {"Limites: IBGE.", "Boundaries: IBGE."},
        {"Autor:", "Author:"},
        {"Licenca: BSD-3-Clause", "License: BSD-3-Clause"},
        {"Setas: mover", "Arrows: pan"},
        {"#: zoom +  *: zoom -", "#: zoom in  *: out"},
        {"0: inicio  5: atualizar", "0: home  5: refresh"},
        {"Qualquer tecla: fechar", "Any key: close"},
        {"Setas: rolar", "Arrows: scroll"},
        {"Tecla: IP do proxy", "Any key: proxy IP"},
        {"Sem proxy definido", "No proxy set"},
        {"Tentando proxy...", "Trying proxy..."},
        {"Nenhum tile carregou. ", "No tiles loaded. "},
    };

    private Lang() { }

    public static String t(int id) {
        return S[id][current];
    }

    public static String[] menu() {
        return new String[] {
            "Zoom +", "Zoom -", t(HOME), t(REFRESH), t(PRODUCT),
            t(PROXY_IP), t(LANGUAGE), t(ABOUT)
        };
    }
}
