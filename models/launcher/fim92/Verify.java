import java.nio.file.*;
import com.google.gson.*;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.pojo.*;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.resource.serialize.*;
import com.github.mcmodderanchor.simplebedrockmodel.v2.common.model.baked.*;
import com.github.mcmodderanchor.simplebedrockmodel.v1.common.animation.BedrockAnimation;
public class Verify {
 public static void main(String[] args)throws Exception{
  Gson gson=new GsonBuilder().registerTypeAdapter(org.joml.Vector3f.class,new Vector3fSerializer())
   .registerTypeAdapter(AnimationKeyframes.class,new AnimationKeyframesSerializer())
   .registerTypeAdapter(CubesItem.class,new CubesItem.Deserializer()).create();
  Path root=Path.of(args[0]);
  for(String n:new String[]{"fim92","javelin"}){
   for(boolean l:new boolean[]{true,false}){
    String m=l?"launcher/"+n:"missile/"+n+"_missile";
    var pojo=gson.fromJson(Files.readString(root.resolve("models/bedrock/"+m+".json")),BedrockModelPOJO.class);
    var names=new java.util.LinkedHashSet<String>();
    for(var bone:pojo.getGeometryModelNew().getBones())names.add(bone.getName());
    var model=BakedBedrockModel.bake(pojo,new BakerOptions(names,names,java.util.Set.of(),true,false,true));
    for(String name:names)if(model.getIndex(name)<0)throw new AssertionError(name);
    if(model.bones().length!=(l?(n.equals("javelin")?10:9):2))throw new AssertionError();
    System.out.println("vertices="+java.util.Arrays.stream(model.chunks()).mapToInt(c->c.vertexCount()+4*c.quadCount()).sum());
    System.out.println(m+" bones="+model.bones().length+" chunks="+model.chunks().length);
    if(model.chunks().length==0)throw new AssertionError();
    var instance=model.createInstance();
    if(l)for(String b: names) System.out.printf("%s %s%n",b,instance.getGlobalTransform(model.getIndex(b)).getTranslation(new org.joml.Vector3f()));
    try(var stream=new java.io.DataOutputStream(Files.newOutputStream(Path.of("../"+n+"/"+(l?"launcher":"missile")+"_baked.bin")))){
     for(var chunk:model.chunks()){
      var data=chunk.vertices();
      var mat=instance.getGlobalTransform(chunk.attachBoneIndex());
      for(int ix=0;ix<data.vertexCount();ix++){
       var point=mat.transformPosition(data.positions()[ix*3],data.positions()[ix*3+1],data.positions()[ix*3+2],new org.joml.Vector3f());
       stream.writeFloat(point.x);stream.writeFloat(point.y);stream.writeFloat(point.z);
       stream.writeFloat(data.uvs()[2*ix]);stream.writeFloat(data.uvs()[2*ix+1]);
      }
     }
    }
    if(l){
     var file=gson.fromJson(Files.readString(root.resolve("animations/bedrock/"+m+".json")),BedrockAnimationFile.class);
     var clips=BedrockAnimation.createAnimation(file,model);
     System.out.println("SBM animations="+clips.size());
     if(clips.size()!=7)throw new AssertionError();
    }
   }
  }
 }
}
