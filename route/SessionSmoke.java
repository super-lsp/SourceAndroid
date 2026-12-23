import java.io.IOException;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.IntConsumer;

public final class SessionSmoke {
    static Class<?> cls(String n) throws Exception {
        return Class.forName(n,false,SessionSmoke.class.getClassLoader());
    }
    static Object create(Class<?> cls) throws Exception {
        Constructor<?> ctor=cls.getDeclaredConstructor();
        ctor.setAccessible(true);
        return ctor.newInstance();
    }
    static void run() throws Exception {
        for(String n: new String[]{"SteamSession","SteamDownloadActivity","SteamTransfer"}) {
            Class<?> cl=cls("com.sourceandroid."+n);
            System.out.println(n+" linked "+cl.getDeclaredMethods().length);
        }
        Class<?> session=cls("com.sourceandroid.SteamSession");
        Class<?> req=cls("com.sourceandroid.SteamSession$CdnRequest");
        Class<?> dep=cls("com.sourceandroid.SteamSession$Depot");
        Class<?> srv=cls("in.dragonbra.javasteam.steam.cdn.Server");
        Object a=create(srv), b=create(srv);
        System.out.println("Local CDN stubs, no network I/O");
        Constructor<?> ctor=dep.getDeclaredConstructor(int.class,int.class,long.class,byte[].class);
        ctor.setAccessible(true);
        Object depot=ctor.newInstance(0,0,0L,new byte[0]);
        Field servers=session.getDeclaredField("servers");
        servers.setAccessible(true);
        Method get=session.getDeclaredMethod("fromCdn",dep,req,String.class,IntConsumer.class);
        get.setAccessible(true);
        final List<String> calls=new ArrayList<>();
        Object stub=Proxy.newProxyInstance(req.getClassLoader(),new Class<?>[]{req},(p,m,args)->{
            if(!m.getName().equals("run"))throw new AssertionError(m.getName());
            if(args[0]!=a && args[0]!=b)throw new AssertionError();
            calls.add(args[0]==a?"A":"B");
            if(args[0]==b)throw new IOException("fake network failure");
            return "ok";
        });
        Object s=create(session);
        servers.set(s,Arrays.asList(a,b));
        IntConsumer manifest=i->{ if(i!=1)throw new AssertionError(); };
        for (IntConsumer progress:new IntConsumer[]{manifest,null,null,manifest}){
            Object result=get.invoke(s,depot,stub,"stub error",progress);
            if(!"ok".equals(result))throw new AssertionError();
        }
        System.out.println("APK fromCdn calls "+calls);
        if(!calls.equals(Arrays.asList("A","A","B","A","A")))throw new AssertionError();
        System.out.println("PASS: both manifests keep original order, chunk rotates and recovers");
    }
    public static void main(String[] args){
        try{ run(); System.exit(0); }catch(Throwable error){error.printStackTrace();System.exit(1);}
    }
}