package com.kamay.admin;

import org.json.JSONObject;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;

final class AdminApi {
    private static final String ENDPOINT="https://lzeulzoztkpljvqjdxak.supabase.co/functions/v1/kamay-admin";

    static String send(String code,String email,String password) {
        HttpsURLConnection conn=null;
        try {
            JSONObject payload=new JSONObject().put("action",email==null?"check":"create");
            if(email!=null)payload.put("email",email).put("password",password);
            byte[] data=payload.toString().getBytes(StandardCharsets.UTF_8);
            conn=(HttpsURLConnection)new URL(ENDPOINT).openConnection();
            conn.setRequestMethod("POST");
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(25000);
            conn.setRequestProperty("Authorization","Bearer "+code);
            conn.setRequestProperty("Content-Type","application/json");
            conn.setDoOutput(true);
            conn.setFixedLengthStreamingMode(data.length);
            try(OutputStream out=conn.getOutputStream()){out.write(data);}
            int status=conn.getResponseCode();
            InputStream stream=status>=400 ? conn.getErrorStream() : conn.getInputStream();
            if(stream==null)return "unavailable";
            try(BufferedReader reader=new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))){
                String line=reader.readLine();
                if(line==null||line.length()>512)return "unavailable";
                String result=new JSONObject(line).optString("code","");
                if("ok".equals(result)&&status!=200 || "created".equals(result)&&status!=201)return "uncertain";
                return result;
            }
        }catch(Exception e){return email==null?"offline":"uncertain";}
        finally{if(conn!=null)conn.disconnect();}
    }
}
