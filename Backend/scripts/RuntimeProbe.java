import com.sun.tools.attach.VirtualMachine;
import java.time.Instant;
import javax.management.*;
import javax.management.openmbean.CompositeData;
import javax.management.remote.*;

/** Local QA diagnostics; no remote management endpoint is exposed. */
class RuntimeProbe {
    public static void main(String[] args) throws Exception {
        var vm=VirtualMachine.attach("1");
        String address;
        try { address=vm.startLocalManagementAgent(); } finally { vm.detach(); }
        try(var connection=JMXConnectorFactory.connect(new JMXServiceURL(address))){
            var server=connection.getMBeanServerConnection();
            do {
                var heap=(CompositeData)server.getAttribute(new ObjectName("java.lang:type=Memory"),"HeapMemoryUsage");
                long count=0,time=0;
                for(var bean:server.queryNames(new ObjectName("java.lang:type=GarbageCollector,*"),null)){
                    count+=(Long)server.getAttribute(bean,"CollectionCount");
                    time+=(Long)server.getAttribute(bean,"CollectionTime");
                }
                var pools=new StringBuilder();
                for(var bean:server.queryNames(new ObjectName("com.zaxxer.hikari:type=Pool (*)"),null)){
                    if(!pools.isEmpty())pools.append(',');
                    pools.append("{\"active\":").append(server.getAttribute(bean,"ActiveConnections"))
                         .append(",\"idle\":").append(server.getAttribute(bean,"IdleConnections"))
                         .append(",\"total\":").append(server.getAttribute(bean,"TotalConnections"))
                         .append(",\"waiting\":").append(server.getAttribute(bean,"ThreadsAwaitingConnection")).append('}');
                }
                System.out.println("{\"time\":\""+Instant.now()+"\",\"heapUsed\":"+heap.get("used")+
                    ",\"heapCommitted\":"+heap.get("committed")+",\"heapMax\":"+heap.get("max")+
                    ",\"gcCount\":"+count+",\"gcMs\":"+time+",\"pools\":["+pools+"]}");
                if(args.length>0 && args[0].equals("once"))break;
                Thread.sleep(1000);
            } while(true);
        }
    }
}
