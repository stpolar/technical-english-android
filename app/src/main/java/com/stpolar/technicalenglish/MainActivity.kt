package com.stpolar.technicalenglish

import android.app.Activity
import android.app.AlertDialog
import android.content.ContentValues
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeech.Engine
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import android.util.Xml
import java.util.Locale
import java.util.zip.ZipInputStream

data class Course(val id:Long,val term:String,val meaning:String,val example:String,val category:String,val favorite:Boolean,val reviewed:Int,val correct:Int,val wrong:Int,val difficulty:Int,val lastReviewed:Long)
class Db(context:Activity):SQLiteOpenHelper(context,"technical_english.db",null,3){
 override fun onCreate(db:SQLiteDatabase){
  db.execSQL("CREATE TABLE courses(id INTEGER PRIMARY KEY AUTOINCREMENT,term TEXT NOT NULL,meaning TEXT NOT NULL,example TEXT NOT NULL,category TEXT NOT NULL DEFAULT 'Workplace',favorite INTEGER NOT NULL DEFAULT 0,reviewed INTEGER NOT NULL DEFAULT 0,correct INTEGER NOT NULL DEFAULT 0,wrong INTEGER NOT NULL DEFAULT 0,difficulty INTEGER NOT NULL DEFAULT 2,lastReviewed INTEGER NOT NULL DEFAULT 0)")
  seed(db)
 }
 override fun onUpgrade(db:SQLiteDatabase,old:Int,now:Int){
  // Migrations are idempotent: earlier app builds already had category despite a lower DB version.
  fun hasColumn(name:String):Boolean {
   db.rawQuery("PRAGMA table_info(courses)",null).use{c->while(c.moveToNext())if(c.getString(c.getColumnIndexOrThrow("name"))==name)return true}
   return false
  }
  val columns=listOf(
   "category" to "TEXT NOT NULL DEFAULT 'Workplace'",
   "correct" to "INTEGER NOT NULL DEFAULT 0",
   "wrong" to "INTEGER NOT NULL DEFAULT 0",
   "difficulty" to "INTEGER NOT NULL DEFAULT 2",
   "lastReviewed" to "INTEGER NOT NULL DEFAULT 0"
  )
  columns.forEach{(name,definition)->if(!hasColumn(name))db.execSQL("ALTER TABLE courses ADD COLUMN $name $definition")}
 }
 private fun seed(db:SQLiteDatabase){
  val rows=listOf(
   arrayOf("on track","按计划进行","The project is on track for Friday's release.","Workplace"),
   arrayOf("stand-up","每日站会","Let's discuss blockers in the stand-up.","Workplace"),
   arrayOf("narrow it down","缩小范围","Can we narrow it down to two options?","Workplace"),
   arrayOf("circle back","之后再讨论/回复","I'll circle back with an update tomorrow.","Workplace"),
   arrayOf("raise a concern","提出顾虑","I'd like to raise a concern about the timeline.","Workplace"),
   arrayOf("service degraded","服务性能下降","The service is degraded in one region.","Technical"),
   arrayOf("root cause","根本原因","We are still investigating the root cause.","Technical"),
   arrayOf("roll back","回滚","We may need to roll back the deployment.","Technical"),
   arrayOf("reproduce the issue","复现问题","I can't reproduce the issue locally.","Technical"),
   arrayOf("mitigate","缓解/减轻","The hotfix should mitigate the impact.","Technical"),
   arrayOf("deployment","部署","The deployment was completed without downtime.","Technical"),
   arrayOf("latency","延迟","We noticed increased latency after the update.","Technical"),
   arrayOf("throughput","吞吐量","The new cache improves throughput.","Technical"),
   arrayOf("incident","事故/故障事件","We opened an incident and started investigating.","Technical"),
   arrayOf("workaround","临时解决方案","As a workaround, restart the worker.","Technical"),
   arrayOf("backward compatible","向后兼容","The API change is backward compatible.","Technical"),
   arrayOf("ownership","负责/所有权","Who has ownership of this service?","Workplace"),
   arrayOf("align on","就……达成一致","Let's align on the priorities first.","Workplace"),
   arrayOf("blocker","阻碍事项","The database migration is our main blocker.","Workplace"),
   arrayOf("trade-off","权衡取舍","There is a trade-off between cost and speed.","Workplace")
  )
  rows.forEach{r->db.insert("courses",null,ContentValues().apply{put("term",r[0]);put("meaning",r[1]);put("example",r[2]);put("category",r[3])})}
 }
 fun all():List<Course>{
  val out=mutableListOf<Course>()
  readableDatabase.rawQuery("SELECT id,term,meaning,example,category,favorite,reviewed,correct,wrong,difficulty,lastReviewed FROM courses ORDER BY term COLLATE NOCASE",null).use{c->while(c.moveToNext())out.add(Course(c.getLong(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getInt(5)==1,c.getInt(6),c.getInt(7),c.getInt(8),c.getInt(9),c.getLong(10)))}
  return out
 }
 fun save(id:Long?,term:String,meaning:String,example:String,category:String,difficulty:Int){
  val v=ContentValues().apply{put("term",term);put("meaning",meaning);put("example",example);put("category",category);put("difficulty",difficulty)}
  if(id==null)writableDatabase.insert("courses",null,v)else writableDatabase.update("courses",v,"id=?",arrayOf(id.toString()))
 }
 fun delete(id:Long){writableDatabase.delete("courses","id=?",arrayOf(id.toString()))}
 fun favorite(c:Course){writableDatabase.execSQL("UPDATE courses SET favorite=? WHERE id=?",arrayOf(if(c.favorite)0 else 1,c.id))}
 fun result(c:Course,known:Boolean){
  writableDatabase.execSQL("UPDATE courses SET reviewed=reviewed+1,correct=correct+?,wrong=wrong+?,lastReviewed=? WHERE id=?",arrayOf(if(known)1 else 0,if(known)0 else 1,System.currentTimeMillis(),c.id))
 }
 fun import(rows:List<JSONObject>):Int{
  var n=0;writableDatabase.beginTransaction()
  try{rows.forEach{o->val term=o.optString("term").trim();if(term.isNotEmpty()){
   val v=ContentValues().apply{put("term",term);put("meaning",o.optString("meaning"));put("example",o.optString("example"));put("category",o.optString("category","Workplace"));if(o.has("difficulty"))put("difficulty",o.optInt("difficulty",2))}
   val q=writableDatabase.rawQuery("SELECT id FROM courses WHERE lower(term)=lower(?)",arrayOf(term));val id=if(q.moveToFirst())q.getLong(0)else -1L;q.close()
   if(id<0)writableDatabase.insert("courses",null,v)else writableDatabase.update("courses",v,"id=?",arrayOf(id.toString()));n++
  }};writableDatabase.setTransactionSuccessful()}finally{writableDatabase.endTransaction()};return n
 }
}
class MainActivity:Activity(),TextToSpeech.OnInitListener{
 private lateinit var db:Db;private lateinit var list:LinearLayout;private lateinit var status:TextView
 private var filter="全部";private var query="";private var mode="词库";private var quiz:List<Course> = emptyList();private var quizIndex=0;private var tts:TextToSpeech?=null;private var ttsReady=false
 private val pickImport=41;private val pickExport=42
 override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);db=Db(this);tts=TextToSpeech(this,this);render()}
 override fun onInit(statusCode:Int){ttsReady=statusCode==TextToSpeech.SUCCESS;if(ttsReady)tts?.language=Locale.US}
 override fun onDestroy(){tts?.stop();tts?.shutdown();super.onDestroy()}
 private fun dp(v:Int)=(v*resources.displayMetrics.density).toInt()
 private fun text(s:String,size:Float=15f,color:Int=0xFF344054.toInt())=TextView(this).apply{text=s;textSize=size;setTextColor(color)}
 private fun button(s:String,action:()->Unit)=Button(this).apply{text=s;textSize=12f;isAllCaps=false;setOnClickListener{action()}}
 private fun render(){
  val root=LinearLayout(this).apply{orientation=1;setPadding(dp(16),dp(14),dp(16),dp(10));setBackgroundColor(0xFFF5F7FA.toInt())}
  root.addView(text("Technical English",26f,0xFF182230.toInt()).apply{typeface=Typeface.DEFAULT_BOLD})
  root.addView(text("离线英语学习 · 职场沟通 · 软件工程与技术",13f,0xFF667085.toInt()))
  val nav=LinearLayout(this).apply{orientation=0;setPadding(0,dp(10),0,dp(8))}
  listOf("首页","词库","练习","数据").forEach{tab->nav.addView(button(tab){mode=tab;render()},LinearLayout.LayoutParams(0,dp(42),1f))}
  root.addView(nav)
  status=text("",13f,0xFF667085.toInt());root.addView(status)
  val scroll=ScrollView(this);list=LinearLayout(this).apply{orientation=1};scroll.addView(list);root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f));setContentView(root)
  when(mode){"首页"->home(); "练习"->practice(); "数据"->stats();else->library()}
 }
 private fun home(){
  val all=db.all();val due=all.filter{it.lastReviewed==0L||System.currentTimeMillis()-it.lastReviewed>24*60*60*1000L}
  status.text="本地数据库 · 无需联网"
  list.addView(text("今天，学一点真正用得上的英语",21f,0xFF182230.toInt()).apply{setPadding(0,dp(12),0,dp(12));typeface=Typeface.DEFAULT_BOLD})
  val cards=listOf("课程总数" to all.size,"待复习" to due.size,"收藏" to all.count{it.favorite},"练习正确" to all.sumOf{it.correct})
  cards.chunked(2).forEach{pair->val row=LinearLayout(this);pair.forEach{(label,n)->val box=LinearLayout(this).apply{orientation=1;setPadding(dp(14),dp(12),dp(14),dp(12));setBackgroundColor(-1)};box.addView(text(n.toString(),25f,0xFF175CD3.toInt()));box.addView(text(label,13f));row.addView(box,LinearLayout.LayoutParams(0,dp(78),1f).apply{setMargins(dp(3),dp(3),dp(3),dp(3))})};list.addView(row)}
  list.addView(button("开始今日复习（${due.size} 条）"){startQuiz(due)})
  list.addView(button("开始随机练习"){startQuiz(all.shuffled().take(10))})
  list.addView(button("管理课程词库"){mode="词库";render()})
  list.addView(button("导入课程文件"){openImport()})
  list.addView(button("导出备份文件"){exportJson()})
  list.addView(button("检查 / 安装英语语音数据"){installVoice()})
  list.addView(text("建议：每天学习 10–15 个词组，先听发音，再尝试回忆含义和例句。",14f).apply{setPadding(0,dp(14),0,0)})
 }
 private fun library(){
  val all=db.all();status.text="共 ${all.size} 条 · 收藏 ${all.count{it.favorite}} 条 · 已复习 ${all.sumOf{it.reviewed}} 次"
  val actions=LinearLayout(this)
  actions.addView(button("＋ 新增"){edit(null)},LinearLayout.LayoutParams(0,dp(44),1f))
  actions.addView(button("导入文件"){openImport()},LinearLayout.LayoutParams(0,dp(44),1f))
  actions.addView(button("导出备份"){exportJson()},LinearLayout.LayoutParams(0,dp(44),1f));list.addView(actions)
  val search=EditText(this).apply{hint="搜索英文、中文或例句";setSingleLine(true);setText(query);textSize=15f}
  list.addView(search);search.addTextChangedListener(object:android.text.TextWatcher{override fun beforeTextChanged(s:CharSequence?,st:Int,c:Int,a:Int){};override fun onTextChanged(s:CharSequence?,st:Int,b:Int,c:Int){query=s.toString();refreshLibrary()};override fun afterTextChanged(s:android.text.Editable?) {}})
  val filters=LinearLayout(this);listOf("全部","收藏","Workplace","Technical").forEach{f->filters.addView(button(f){filter=f;refreshLibrary()},LinearLayout.LayoutParams(0,dp(40),1f))};list.addView(filters)
  refreshLibrary()
 }
 private fun refreshLibrary(){
  if(!::list.isInitialized)return
  val all=db.all();val items=all.filter{(filter=="全部"||(filter=="收藏"&&it.favorite)||it.category==filter)&& (query.isBlank()||it.term.contains(query,true)||it.meaning.contains(query,true)||it.example.contains(query,true))}
  status.text="显示 ${items.size} / ${all.size} 条课程"
  // Preserve search and filter controls; rebuild only cards after the first four library views.
  while(list.childCount>3)list.removeViewAt(3)
  items.forEach{c->
   val card=LinearLayout(this).apply{orientation=1;setPadding(dp(12),dp(10),dp(12),dp(8));setBackgroundColor(-1)}
   val top=LinearLayout(this).apply{gravity=Gravity.CENTER_VERTICAL}
   top.addView(text(c.term,19f,0xFF182230.toInt()).apply{typeface=Typeface.DEFAULT_BOLD},LinearLayout.LayoutParams(0,-2,1f))
   top.addView(button(if(c.favorite)"★" else "☆"){db.favorite(c);refreshLibrary()})
   card.addView(top);card.addView(text(c.meaning));card.addView(text(c.example,14f,0xFF667085.toInt()))
   card.addView(text("${c.category} · 难度 ${c.difficulty}/5 · 复习 ${c.reviewed} 次",12f,0xFF98A2B3.toInt()))
   val row=LinearLayout(this).apply{gravity=Gravity.END}
   row.addView(button("发音"){speak(c.term)});row.addView(button("复习"){startQuiz(listOf(c))});row.addView(button("编辑"){edit(c)})
   row.addView(button("删除"){AlertDialog.Builder(this@MainActivity).setMessage("删除 ${c.term}？").setNegativeButton("取消",null).setPositiveButton("删除"){_,_->db.delete(c.id);refreshLibrary()}.show()})
   card.addView(row);list.addView(card);list.addView(View(this).apply{layoutParams=LinearLayout.LayoutParams(-1,dp(8))})
  }
 }
 private fun edit(c:Course?){
  val box=LinearLayout(this).apply{orientation=1;setPadding(dp(18),dp(6),dp(18),0)}
  fun field(h:String,v:String="")=EditText(this).apply{hint=h;setText(v);textSize=15f}
  val term=field("英文词组",c?.term.orEmpty());val meaning=field("中文释义",c?.meaning.orEmpty());val example=field("英文例句",c?.example.orEmpty());val category=field("分类：Workplace / Technical",c?.category?:"Workplace");val diff=field("难度 1–5",c?.difficulty?.toString()?:"2")
  listOf(term,meaning,example,category,diff).forEach{box.addView(it)}
  AlertDialog.Builder(this).setTitle(if(c==null)"新增课程" else "编辑课程").setView(box).setNegativeButton("取消",null).setPositiveButton("保存"){_,_->if(term.text.isNotBlank()){db.save(c?.id,term.text.toString().trim(),meaning.text.toString(),example.text.toString(),category.text.toString().ifBlank{"Workplace"},diff.text.toString().toIntOrNull()?.coerceIn(1,5)?:2);render()}}.show()
 }
 private fun practice(){
  status.text="主动回忆比反复阅读更有效"
  list.addView(text("选择练习方式",21f,0xFF182230.toInt()).apply{setPadding(0,dp(12),0,dp(10))})
  list.addView(button("英译中：看到英文回忆中文"){startQuiz(db.all().shuffled().take(10),true)})
  list.addView(button("中译英：看到中文回忆英文"){startQuiz(db.all().shuffled().take(10),false)})
  list.addView(button("错词专项练习"){startQuiz(db.all().filter{it.wrong>it.correct}.sortedByDescending{it.wrong-it.correct})})
  list.addView(button("收藏专项练习"){startQuiz(db.all().filter{it.favorite})})
  list.addView(button("听发音练习"){val c=db.all().randomOrNull();if(c!=null){speak(c.term);AlertDialog.Builder(this).setMessage("听完后尝试拼写：${c.term}").setPositiveButton("显示答案"){_,_->AlertDialog.Builder(this).setMessage("${c.term}\n${c.meaning}\n${c.example}").setPositiveButton("好",null).show()}.show()}})
 }
 private var showEnglish=true
 private fun startQuiz(items:List<Course>,english:Boolean=true){if(items.isEmpty()){Toast.makeText(this,"当前没有可练习的课程",Toast.LENGTH_SHORT).show();return};quiz=items;quizIndex=0;showEnglish=english;showQuestion()}
 private fun showQuestion(){
  if(quizIndex>=quiz.size){AlertDialog.Builder(this).setTitle("本轮完成").setMessage("完成 ${quiz.size} 条练习。继续保持！").setPositiveButton("返回"){_,_->mode="首页";render()}.show();return}
  val c=quiz[quizIndex];val prompt=if(showEnglish)c.term else c.meaning
  val box=LinearLayout(this).apply{orientation=1;setPadding(dp(20),dp(8),dp(20),0)}
  box.addView(text("第 ${quizIndex+1} / ${quiz.size} 题",13f,0xFF667085.toInt()))
  box.addView(text(prompt,26f,0xFF182230.toInt()).apply{setPadding(0,dp(14),0,dp(14));typeface=Typeface.DEFAULT_BOLD})
  if(showEnglish)box.addView(button("播放发音"){speak(c.term)})
  box.addView(text("先在心里回忆答案，再点击显示答案。",14f))
  AlertDialog.Builder(this).setTitle("主动回忆").setView(box).setNegativeButton("不会"){_,_->showAnswer(c)}.setPositiveButton("显示答案"){_,_->showAnswer(c)}.setOnCancelListener{mode="练习";render()}.show()
 }
 private fun showAnswer(c:Course){
  AlertDialog.Builder(this).setTitle(c.term).setMessage("${c.meaning}\n\n${c.example}\n\n复习 ${c.reviewed} 次 · 正确 ${c.correct} · 错误 ${c.wrong}").setNeutralButton("再听一次"){_,_->speak(c.term);nextQuestion()}.setNegativeButton("记错了"){_,_->db.result(c,false);nextQuestion()}.setPositiveButton("记住了"){_,_->db.result(c,true);nextQuestion()}.show()
 }
 private fun nextQuestion(){quizIndex++;showQuestion()}
 private fun stats(){
  val a=db.all();val total=a.sumOf{it.reviewed};val right=a.sumOf{it.correct};status.text="学习数据保存在本机"
  list.addView(text("学习报告",22f,0xFF182230.toInt()).apply{setPadding(0,dp(12),0,dp(12))})
  listOf("词库总量：${a.size}","收藏数量：${a.count{it.favorite}}","复习总次数：$total","答对次数：$right","答错次数：${a.sumOf{it.wrong}}","掌握率：${if(total==0)0 else right*100/total}%","需要加强：${a.count{it.wrong>it.correct}} 条").forEach{list.addView(text(it,17f).apply{setPadding(dp(12),dp(10),0,dp(10))})}
  list.addView(button("导出 JSON 备份"){exportJson()})
  list.addView(button("导入课程文件"){openImport()})
 }
 private fun speak(s:String){if(!ttsReady){installVoice();return};tts?.language=Locale.US;tts?.speak(s,TextToSpeech.QUEUE_FLUSH,null,"term")}
 private fun installVoice(){
  try{val i=Intent(Engine.ACTION_INSTALL_TTS_DATA);startActivity(i)}catch(e:Exception){AlertDialog.Builder(this).setMessage("请在安卓系统设置中打开：系统/语言与输入法/文字转语音输出，选择已安装的英语语音。不同手机菜单名称可能略有不同。").setPositiveButton("好",null).show()}
 }
 private fun openImport(){
  val i=Intent(Intent.ACTION_OPEN_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="*/*";putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("application/json","text/csv","text/comma-separated-values","text/plain","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet","application/vnd.ms-excel"));putExtra(Intent.EXTRA_TITLE,"选择课程文件");addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)}
  try{startActivityForResult(i,pickImport)}catch(e:Exception){Toast.makeText(this,"无法打开系统文件选择器",Toast.LENGTH_LONG).show()}
 }
 private fun exportJson(){
  val i=Intent(Intent.ACTION_CREATE_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="application/json";putExtra(Intent.EXTRA_TITLE,"technical-english-backup.json")}
  startActivityForResult(i,pickExport)
 }
 @Deprecated("Use activity result API")
 override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?){
  super.onActivityResult(requestCode,resultCode,data);if(resultCode!=RESULT_OK)return
  val uri=data?.data?:return
  try{
   if(requestCode==pickExport){val arr=JSONArray();db.all().forEach{c->arr.put(JSONObject().put("term",c.term).put("meaning",c.meaning).put("example",c.example).put("category",c.category).put("difficulty",c.difficulty).put("favorite",c.favorite).put("reviewed",c.reviewed))};contentResolver.openOutputStream(uri)!!.bufferedWriter().use{it.write(arr.toString(2))};Toast.makeText(this,"备份导出成功",Toast.LENGTH_LONG).show();return}
   if(requestCode==pickImport){
    val name=uri.lastPathSegment?.lowercase().orEmpty()
    val rows=if(name.endsWith(".xlsx"))parseXlsx(uri) else {val raw=contentResolver.openInputStream(uri)!!.bufferedReader().use{it.readText()};if(raw.trimStart().startsWith("[")){val a=JSONArray(raw);(0 until a.length()).map{a.getJSONObject(it)}}else parseCsv(raw)}
    val n=db.import(rows);AlertDialog.Builder(this).setMessage("导入/更新成功：$n 条课程。原有收藏和复习记录不会被重置。").setPositiveButton("好"){_,_->render()}.show()
   }
  }catch(e:Exception){AlertDialog.Builder(this).setMessage("文件处理失败：${e.message}\n请确认格式为 JSON、CSV 或 XLSX。").setPositiveButton("好",null).show()}
 }
 private fun parseCsv(raw:String):List<JSONObject>{
  val lines=raw.trim().lines().filter{it.isNotBlank()};if(lines.isEmpty())return emptyList()
  fun split(s:String):List<String>{val out=mutableListOf<String>();val b=StringBuilder();var q=false;var i=0;while(i<s.length){val ch=s[i];if(ch=='"'){if(q&&i+1<s.length&&s[i+1]=='"'){b.append('"');i++}else q=!q}else if(ch==','&&!q){out.add(b.toString()) ;b.clear()}else b.append(ch);i++};out.add(b.toString());return out}
  val h=split(lines[0]).map{it.trim().lowercase()};return lines.drop(1).map{line->val cols=split(line);JSONObject().apply{h.forEachIndexed{idx,k->if(idx<cols.size)put(k,cols[idx].trim())}}}
 }
 private fun parseXlsx(uri:Uri):List<JSONObject>{
  val entries=HashMap<String,ByteArray>();ZipInputStream(contentResolver.openInputStream(uri)!!).use{z->var e=z.nextEntry;while(e!=null){if(e.name=="xl/sharedStrings.xml"||e.name=="xl/worksheets/sheet1.xml"){val out=java.io.ByteArrayOutputStream();val buf=ByteArray(8192);while(true){val n=z.read(buf);if(n<=0)break;out.write(buf,0,n)};entries[e.name]=out.toByteArray()};e=z.nextEntry}}
  fun xml(bytes:ByteArray)=Xml.newPullParser().apply{setInput(bytes.inputStream(),"UTF-8")}
  val shared=mutableListOf<String>();entries["xl/sharedStrings.xml"]?.let{p->val x=xml(p);var ev=x.eventType;val sb=StringBuilder();while(ev!=XmlPullParser.END_DOCUMENT){if(ev==XmlPullParser.START_TAG&&x.name=="t")sb.setLength(0);if(ev==XmlPullParser.TEXT)sb.append(x.text);if(ev==XmlPullParser.END_TAG&&x.name=="si")shared.add(sb.toString());ev=x.next()}}
  val bytes=entries["xl/worksheets/sheet1.xml"]?:throw IllegalArgumentException("找不到工作表")
  val rows=mutableListOf<List<String>>();val p=xml(bytes);var ev=p.eventType;var row=mutableListOf<String>();var value="";var type="";var inCell=false
  while(ev!=XmlPullParser.END_DOCUMENT){if(ev==XmlPullParser.START_TAG){when(p.name){"row"->row=mutableListOf();"c"->{inCell=true;type=p.getAttributeValue(null,"t")?:"";value=""};"v"->value=""}}else if(ev==XmlPullParser.TEXT&&inCell)value+=p.text else if(ev==XmlPullParser.END_TAG){when(p.name){"c"->{row.add(if(type=="s")shared.getOrNull(value.toIntOrNull()?:-1).orEmpty()else value);inCell=false};"row"->rows.add(row)}};ev=p.next()}
  if(rows.isEmpty())return emptyList();val headers=rows.first().map{it.trim().lowercase()};return rows.drop(1).map{r->JSONObject().apply{headers.forEachIndexed{i,k->if(i<r.size)put(k,r[i])}}}
 }
}
