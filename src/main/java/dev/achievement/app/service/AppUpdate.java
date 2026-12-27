package dev.achievement.app.service;

import java.io.*;
import java.net.*;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.function.IntConsumer;

/** Stable release channel. The manifest cannot choose a download host, filename or command. */
public final class AppUpdate {
    public static final String REPOSITORY = "https://github.com/Finaway-sustain/personal-achievement-system";
    private static final String PRODUCT = "personal-achievement-system";
    public static final String BUILD_VERSION = currentVersion();
    public static final String VERSION = BUILD_VERSION.replace("-SNAPSHOT", "");
    private static final long MAX_SIZE = 256L*1024*1024;
    public record Release(String version, long size, String sha256) {}

    private static String currentVersion() {
        try (var in=AppUpdate.class.getResourceAsStream("/app-version.properties")) {
            Properties p=new Properties();
            p.load(Objects.requireNonNull(in));
            return p.getProperty("version");
        } catch(IOException ex){ throw new ExceptionInInitializerError(ex); }
    }

    public static Release check() throws IOException {
        try(var in=open(URI.create(REPOSITORY+"/releases/latest/download/update.properties"))) {
            return parse(in);
        }
    }

    static Release parse(InputStream in) throws IOException {
        byte[] bytes=in.readNBytes(4097);
        if(bytes.length>4096) throw new IOException("更新清单过大");
        Properties p=new Properties();
        p.load(new ByteArrayInputStream(bytes));
        String version=p.getProperty("version","");
        String hash=p.getProperty("sha256","");
        if(!PRODUCT.equals(p.getProperty("product")) || !validVersion(version) || !hash.matches("[0-9a-f]{64}"))
            throw new IOException("更新清单格式错误");
        try {
            long size=Long.parseLong(p.getProperty("size",""));
            if(size<=0 || size>MAX_SIZE) throw new IOException("安装包大小无效");
            return new Release(version,size,hash);
        } catch(NumberFormatException ex){throw new IOException("安装包大小无效",ex);}
    }

    private static boolean validVersion(String v){return v.matches("(0|[1-9][0-9]{0,4})(\\.(0|[1-9][0-9]{0,4})){2}");}
    public static boolean newer(String candidate,String installed){
        if(!validVersion(candidate)||!validVersion(installed)) throw new IllegalArgumentException("版本号格式错误");
        var left=candidate.split("\\.");
        var right=installed.split("\\.");
        for(int i=0;i<3;i++){
            int comparison=Integer.compare(Integer.parseInt(left[i]),Integer.parseInt(right[i]));
            if(comparison!=0) return comparison>0;
        }
        return false;
    }
    static boolean trusted(URI u) {
        return "https".equalsIgnoreCase(u.getScheme()) && u.getUserInfo()==null && (u.getPort()==-1 || u.getPort()==443)
                && Set.of("github.com","release-assets.githubusercontent.com","objects.githubusercontent.com").contains(Objects.toString(u.getHost(),""));
    }
    private static InputStream open(URI uri) throws IOException {
        for(int i=0;i<6;i++){
            if(!trusted(uri)) throw new IOException("更新下载地址无效");
            var conn=(HttpURLConnection)uri.toURL().openConnection();
            conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(10000);conn.setReadTimeout(30000);
            conn.setRequestProperty("User-Agent","PersonalAchievementSystem/"+VERSION);
            conn.setUseCaches(false);
            try {
                int code=conn.getResponseCode();
                if(code==200) return conn.getInputStream();
                if(!Set.of(301,302,303,307,308).contains(code)) throw new IOException("更新服务器返回 HTTP "+code);
                String location=conn.getHeaderField("Location");
                if(location==null) throw new IOException("更新地址缺少重定向目标");
                uri=uri.resolve(location);
                conn.disconnect();
            } catch(IOException | RuntimeException ex){conn.disconnect();throw ex;}
        }
        throw new IOException("更新下载重定向过多");
    }

    public static Path download(Release release,Path directory,IntConsumer progress) throws IOException {
        if(!newer(release.version(),VERSION)) throw new IOException("只能安装更高版本");
        String filename=PRODUCT+"-"+release.version()+".msi";
        URI uri=URI.create(REPOSITORY+"/releases/download/v"+release.version()+"/"+filename);
        try(var in=open(uri)){return save(in,release,directory,progress);}
    }

    static Path save(InputStream in,Release release,Path directory,IntConsumer progress) throws IOException {
        Files.createDirectories(directory);
        Path temp=Files.createTempFile(directory,"download-",".part");
        try {
            MessageDigest digest;
            try { digest=MessageDigest.getInstance("SHA-256"); } catch(NoSuchAlgorithmException ex){ throw new AssertionError(ex); }
            long count=0; int last=-1;
            try(var out=Files.newOutputStream(temp)){
                byte[] buffer=new byte[65536];
                for(int n;(n=in.read(buffer))!=-1;){
                    count+=n;
                    if(count>release.size()) throw new IOException("下载大小与清单不符");
                    digest.update(buffer,0,n);out.write(buffer,0,n);
                    int percent=(int)(100*count/release.size());
                    if(percent!=last){progress.accept(percent);last=percent;}
                }
            }
            if(count!=release.size() || !HexFormat.of().formatHex(digest.digest()).equals(release.sha256()))
                throw new IOException("安装包完整性校验失败，请重试");
            Path ready=directory.resolve(PRODUCT+"-"+release.version()+".msi");
            Files.move(temp,ready,StandardCopyOption.REPLACE_EXISTING);
            return ready;
        } finally {Files.deleteIfExists(temp);}
    }
}
