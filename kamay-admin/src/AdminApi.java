package com.kamay.admin;

import org.json.JSONObject;
import java.io.*;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import javax.net.ssl.HttpsURLConnection;

final class AdminApi {
    private static final String ENDPOINT="https://lzeulzoztkpljvqjdxak.supabase.co/functions/v1/kamay-admin";

    static JSONObject fields(String... pairs){
        JSONObject x=new JSONObject();
        try{for(int i=0;i<pairs.length;i+=2)x.put(pairs[i],pairs[i+1]);}
        catch(Exception e){throw new IllegalArgumentException();}
        return x;
    }
    static JSONObject number(JSONObject data,String name,int n){
        try{data.put(name,n);}catch(Exception e){throw new IllegalArgumentException();}
        return data;
    }
    static String send(String code,String email,String password) {
        return call(code,email==null?fields("action","check"):fields("action","create","email",email,"password",password)).optString("code");
    }
    static JSONObject call(String code,JSONObject payload){
        String action=payload.optString("action","");
        boolean canal=action.startsWith("canal_");
        if(canal&&payload.optString("before","").isEmpty())payload.remove("before");
        boolean reading=action.matches("canal_(thread|inbox|news)")||action.equals("inbox")||action.equals("check")||action.equals("detail")||action.equals("list")||
            action.equals("clients")||action.equals("bookings");
        HttpsURLConnection conn=null;
        try{
            byte[] data=payload.toString().getBytes(StandardCharsets.UTF_8);
            conn=(HttpsURLConnection)new URL(canal?ENDPOINT.replace("/kamay-admin","/kamay-canal"):action.matches("enroll|inbox|approve|reject")?ENDPOINT.replace("/kamay-admin","/kamay-solicitudes"):ENDPOINT).openConnection();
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
            // Some HTTP implementations omit the body of a streaming 401 response.
            if(status==401||status==403)return fields("code","denied");
            if(status==429)return fields("code","limit");
            InputStream stream=status>=400 ? conn.getErrorStream() : conn.getInputStream();
            if(stream==null)throw new IOException();
            try(InputStream input=stream;ByteArrayOutputStream bytes=new ByteArrayOutputStream()){
                byte[] buf=new byte[4096];
                int n;
                while((n=input.read(buf))!=-1){
                    if(bytes.size()+n>524288)throw new IOException();
                    bytes.write(buf,0,n);
                }
                JSONObject response=new JSONObject(new String(bytes.toByteArray(),StandardCharsets.UTF_8));
                String result=response.optString("code","");
                if((("ok".equals(result)||"saved".equals(result))&&status!=200)||
                    ("created".equals(result)&&status!=201)||result.isEmpty())throw new IOException();
                return response;
            }
        }catch(Exception e){return fields("code",reading?"offline":"uncertain");}
        finally{if(conn!=null)conn.disconnect();}
    }
}
