package com.jxj.ffmpegrtspplayer.vulkan;

import com.jxj.ffmpegrtsp.ai.vulkan.ncnn.*;

import java.util.*;

/** Application postprocessor for YOLOv8 raw DFL output. */
public final class YoloV8 {
    public static final class Config {
        public final int classes,bins,maxCandidates,maxDetections;
        public final float scoreThreshold,nmsThreshold;
        public final boolean classAgnostic;
        private final int[] strides;
        public Config(int classes,int bins,int[] strides,float scoreThreshold,float nmsThreshold,int maxCandidates,int maxDetections,boolean classAgnostic) {
            if(classes<1 || bins<2 || classes>(Integer.MAX_VALUE-4L*bins) || strides==null || strides.length==0 || maxCandidates<1 || maxDetections<1 || maxDetections>maxCandidates ||
               !Float.isFinite(scoreThreshold) || scoreThreshold<0 || scoreThreshold>1 || !Float.isFinite(nmsThreshold) || nmsThreshold<0 || nmsThreshold>1) throw new IllegalArgumentException("Invalid YOLOv8 decoder configuration");
            this.strides=strides.clone();int last=0;for(int stride:this.strides) {if(stride<=last) throw new IllegalArgumentException("Expected increasing positive strides");last=stride;}
            this.classes=classes;this.bins=bins;this.scoreThreshold=scoreThreshold;this.nmsThreshold=nmsThreshold;this.maxCandidates=maxCandidates;this.maxDetections=maxDetections;this.classAgnostic=classAgnostic;
        }
        public int[] strides() {return strides.clone();}
        private int rows(int width,int height) {
            if(width<=0 || height<=0) throw new IllegalArgumentException("Invalid model input extent");
            long rows=0;for(int stride:strides) {
                if(width%stride!=0 || height%stride!=0) throw new IllegalArgumentException("Input extent must be divisible by strides");
                rows+=(long)(width/stride)*(height/stride);
            }
            if(rows>Integer.MAX_VALUE/(classes+4*bins)) throw new IllegalArgumentException("Detector output too large");
            return (int)rows;
        }
        /** Raw head size for this export; validates shape before opening a GPU model. */
        public int outputElements(int width,int height) {return rows(width,height)*(classes+4*bins);}
    }
    public static final class Detection {
        public final int classId;
        public final float score;
        public final double left,top,right,bottom;
        Detection(int id,float score,double[] box) {classId=id;this.score=score;left=box[0];top=box[1];right=box[2];bottom=box[3];}
    }
    /** Independently owned immutable snapshot; no reference to the large raw tensor. */
    public static final class Result {
        public final FrameTransform transform;
        public final List<Detection> detections;
        public final int thresholdCandidates,nmsCandidates;
        Result(FrameTransform transform,List<Detection> boxes,int thresholdCandidates,int nmsCandidates) {
            this.transform=transform;this.detections=Collections.unmodifiableList(new ArrayList<>(boxes));this.thresholdCandidates=thresholdCandidates;this.nmsCandidates=nmsCandidates;
        }
    }
    private static final class Proposal {
        int row,id;float score;double l,t,r,b;double[] source;
    }
    private static final Comparator<Proposal> BEST=(a,b)->{int c=Float.compare(b.score,a.score);return c!=0?c:Integer.compare(a.row,b.row);};
    private final Config config;
    public YoloV8(Config config) {this.config=Objects.requireNonNull(config,"config");}
    public Result decode(float[] values,int[] shape,FrameTransform transform) {
        Objects.requireNonNull(transform,"transform");
        int rows=config.rows(transform.inputWidth,transform.inputHeight);
        int columns=config.classes+4*config.bins;
        if(shape==null || shape.length!=5 || shape[0]!=2 || shape[1]!=columns || shape[2]!=rows || shape[3]!=1 || shape[4]!=1 ||
           values==null || rows>Integer.MAX_VALUE/columns || rows*columns!=values.length) throw new IllegalArgumentException("Expected raw YOLOv8 [rows,4*bins+classes] head");
        PriorityQueue<Proposal> top=new PriorityQueue<>(Math.min(config.maxCandidates,values.length/columns),BEST.reversed());
        int row=0,thresholdCandidates=0;
        for(int stride:config.strides) for(int gy=0;gy<transform.inputHeight/stride;++gy) for(int gx=0;gx<transform.inputWidth/stride;++gx,++row) {
            int offset=row*columns,cls=-1;float logit=Float.NEGATIVE_INFINITY;
            for(int c=0;c<config.classes;++c) {float v=finite(values[offset+4*config.bins+c]);if(v>logit) {logit=v;cls=c;}}
            float score=(float)(1/(1+Math.exp(-logit)));if(score<config.scoreThreshold) continue;
            double[] distance=new double[4];
            for(int side=0;side<4;++side) {
                int start=offset+side*config.bins;float max=-Float.MAX_VALUE;
                for(int bin=0;bin<config.bins;++bin) max=Math.max(max,finite(values[start+bin]));
                double sum=0,weighted=0;for(int bin=0;bin<config.bins;++bin) {double e=Math.exp(values[start+bin]-max);sum+=e;weighted+=bin*e;}
                distance[side]=weighted/sum*stride;
            }
            Proposal p=new Proposal();p.row=row;p.id=cls;p.score=score;
            p.l=(gx+.5)*stride-distance[0];p.t=(gy+.5)*stride-distance[1];p.r=(gx+.5)*stride+distance[2];p.b=(gy+.5)*stride+distance[3];
            p.source=transform.toSourceBox(p.l,p.t,p.r,p.b,true);if(p.source==null) continue;++thresholdCandidates;
            if(top.size()<config.maxCandidates) top.add(p);else if(BEST.compare(p,top.peek())<0) {top.poll();top.add(p);}
        }
        ArrayList<Proposal> candidates=new ArrayList<>(top);candidates.sort(BEST);ArrayList<Proposal> kept=new ArrayList<>();ArrayList<Detection> result=new ArrayList<>();
        for(Proposal p:candidates) {
            boolean suppress=false;for(Proposal q:kept) if((config.classAgnostic || p.id==q.id) && iou(p,q)>config.nmsThreshold) {suppress=true;break;}
            if(suppress) continue;kept.add(p);result.add(new Detection(p.id,p.score,p.source));if(result.size()==config.maxDetections) break;
        }
        return new Result(transform,result,thresholdCandidates,candidates.size());
    }
    private static float finite(float value) {if(!Float.isFinite(value)) throw new IllegalArgumentException("Nonfinite detector logit");return value;}
    private static double iou(Proposal a,Proposal b) {
        double intersection=Math.max(0,Math.min(a.r,b.r)-Math.max(a.l,b.l))*Math.max(0,Math.min(a.b,b.b)-Math.max(a.t,b.t));
        double union=(a.r-a.l)*(a.b-a.t)+(b.r-b.l)*(b.b-b.t)-intersection;return union>0?intersection/union:0;
    }
}
