package com.kamay.admin;

/** Canal sugerido por el equipo que envió la solicitud. No acredita identidad ni permisos. */
enum RequestPlatform {
    ANDROID("Android", "WhatsApp"),
    IOS("iOS", "WhatsApp y chat web"),
    DESKTOP("Computadora", "Chat web"),
    UNKNOWN("Sin identificar", "Consultar al barbero");

    final String title, contact;
    RequestPlatform(String title,String contact){
        this.title=title;
        this.contact=contact;
    }

    static RequestPlatform from(String value){
        if("android".equals(value))return ANDROID;
        if("ios".equals(value))return IOS;
        if("desktop".equals(value))return DESKTOP;
        return UNKNOWN;
    }

    String label(){return title+" · "+contact;}
    boolean web(){return this==IOS||this==DESKTOP;}
}
