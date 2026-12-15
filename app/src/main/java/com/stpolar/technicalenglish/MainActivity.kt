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
import android.view.Gravity
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject

data class Course(val id: Long, val term: String, val meaning: String, val example: String, val category: String, val favorite: Boolean, val reviewed: Int)

class Db(context: Activity) : SQLiteOpenHelper(context, "technical_english.db", null, 2) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE courses(id INTEGER PRIMARY KEY AUTOINCREMENT, term TEXT NOT NULL, meaning TEXT NOT NULL, example TEXT NOT NULL, category TEXT NOT NULL DEFAULT 'Workplace', favorite INTEGER NOT NULL DEFAULT 0, reviewed INTEGER NOT NULL DEFAULT 0)")
        seed(db)
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) db.execSQL("ALTER TABLE courses ADD COLUMN category TEXT NOT NULL DEFAULT 'Workplace'")
    }
    private fun seed(db: SQLiteDatabase) {
        val rows = listOf(
            arrayOf("on track","按计划进行","The project is on track for Friday's release.","Workplace"),
            arrayOf("stand-up","每日站会","Let's discuss blockers in the stand-up.","Workplace"),
            arrayOf("narrow it down","缩小范围","Can we narrow it down to two options?","Workplace"),
            arrayOf("circle back","之后再讨论/回复","I'll circle back with an update tomorrow.","Workplace"),
            arrayOf("raise a concern","提出顾虑","I'd like to raise a concern about the timeline.","Workplace"),
            arrayOf("service degraded","服务性能下降","The service is degraded in one region.","Technical"),
            arrayOf("root cause","根本原因","We are still investigating the root cause.","Technical"),
            arrayOf("roll back","回滚","We may need to roll back the deployment.","Technical"),
            arrayOf("reproduce the issue","复现问题","I can't reproduce the issue locally.","Technical"),
            arrayOf("mitigate","缓解/减轻","The hotfix should mitigate the impact.","Technical")
        )
        rows.forEach { r -> val v=ContentValues().apply { put("term",r[0]); put("meaning",r[1]); put("example",r[2]); put("category",r[3]) }; db.insert("courses",null,v) }
    }
    fun all(): List<Course> {
        val out= mutableListOf<Course>()
        readableDatabase.rawQuery("SELECT id,term,meaning,example,category,favorite,reviewed FROM courses ORDER BY id DESC",null).use { c ->
            while(c.moveToNext()) out.add(Course(c.getLong(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getInt(5)==1,c.getInt(6)))
        }
        return out
    }
    fun save(id: Long?, term: String, meaning: String, example: String, category: String) {
        val v=ContentValues().apply { put("term",term); put("meaning",meaning); put("example",example); put("category",category) }
        if(id==null) writableDatabase.insert("courses",null,v) else writableDatabase.update("courses",v,"id=?", arrayOf(id.toString()))
    }
    fun delete(id: Long) { writableDatabase.delete("courses","id=?", arrayOf(id.toString())) }
    fun favorite(c: Course) { val v=ContentValues().apply { put("favorite",if(c.favorite) 0 else 1) }; writableDatabase.update("courses",v,"id=?",arrayOf(c.id.toString())) }
    fun reviewed(id: Long) { writableDatabase.execSQL("UPDATE courses SET reviewed=reviewed+1 WHERE id=?",arrayOf(id)) }
    fun import(rows: List<JSONObject>): Int {
        var count=0
        writableDatabase.beginTransaction()
        try {
            rows.forEach { o ->
                val term=o.optString("term").trim()
                if(term.isNotEmpty()) {
                    val meaning=o.optString("meaning")
                    val example=o.optString("example")
                    val category=o.optString("category","Workplace")
                    val v=ContentValues().apply { put("term",term); put("meaning",meaning); put("example",example); put("category",category) }
                    val existing=writableDatabase.rawQuery("SELECT id FROM courses WHERE lower(term)=lower(?)",arrayOf(term))
                    val id=if(existing.moveToFirst()) existing.getLong(0) else -1L
                    existing.close()
                    if(id==-1L) writableDatabase.insert("courses",null,v) else writableDatabase.update("courses",v,"id=?",arrayOf(id.toString()))
                    count++
                }
            }
            writableDatabase.setTransactionSuccessful()
        } finally { writableDatabase.endTransaction() }
        return count
    }
}

class MainActivity : Activity() {
    private lateinit var db: Db
    private lateinit var list: LinearLayout
    private lateinit var status: TextView
    private var filter = "全部"
    private val picker = 41
    override fun onCreate(savedInstanceState: Bundle?) { super.onCreate(savedInstanceState); db=Db(this); render() }
    private fun dp(v:Int)= (v*resources.displayMetrics.density).toInt()
    private fun render() {
        val root=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(18),dp(18),dp(18),dp(12)); setBackgroundColor(0xFFF7F8FA.toInt()) }
        val title=TextView(this).apply { text="Technical English"; textSize=26f; setTextColor(0xFF182230.toInt()); setTypeface(null,Typeface.BOLD) }
        root.addView(title)
        root.addView(TextView(this).apply { text="职场英语 · 技术英语 · 离线学习"; textSize=14f; setTextColor(0xFF667085.toInt()); setPadding(0,dp(4),0,dp(12)) })
        val actions=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        actions.addView(btn("＋ 新增课程"){ edit(null) }, LinearLayout.LayoutParams(0,dp(44),1f))
        actions.addView(btn("导入课程"){ openImport() }, LinearLayout.LayoutParams(0,dp(44),1f))
        root.addView(actions)
        val filters=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; setPadding(0,dp(10),0,dp(8)) }
        listOf("全部","收藏","Workplace","Technical").forEach { f -> filters.addView(btn(f){ filter=f; render() },LinearLayout.LayoutParams(0,dp(40),1f)) }
        root.addView(filters)
        status=TextView(this).apply { textSize=13f; setTextColor(0xFF667085.toInt()); setPadding(0,dp(4),0,dp(8)) }
        root.addView(status)
        val scroll=ScrollView(this)
        list=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll,LinearLayout.LayoutParams(-1,0,1f))
        setContentView(root)
        refresh()
    }
    private fun btn(label:String, action:()->Unit)=Button(this).apply { text=label; textSize=12f; isAllCaps=false; setOnClickListener { action() } }
    private fun refresh() {
        list.removeAllViews()
        val all=db.all()
        val items=when(filter) { "收藏"->all.filter{it.favorite}; "Workplace","Technical"->all.filter{it.category==filter}; else->all }
        status.text="共 ${all.size} 条课程 · 已复习 ${all.sumOf{it.reviewed}} 次 · 当前显示 ${items.size} 条"
        if(items.isEmpty()) list.addView(TextView(this).apply { text="这里还没有课程，点击“新增课程”或导入课程包。"; textSize=15f; setPadding(dp(12),dp(24),dp(12),dp(24)) })
        items.forEach { c ->
            val card=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(14),dp(12),dp(14),dp(10)); setBackgroundColor(-1) }
            val top=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
            top.addView(TextView(this).apply { text=c.term; textSize=19f; setTypeface(null,Typeface.BOLD); setTextColor(0xFF182230.toInt()) },LinearLayout.LayoutParams(0,-2,1f))
            top.addView(btn(if(c.favorite) "★" else "☆"){ db.favorite(c); refresh() })
            card.addView(top)
            card.addView(TextView(this).apply { text=c.meaning; textSize=15f; setTextColor(0xFF344054.toInt()); setPadding(0,dp(5),0,dp(5)) })
            card.addView(TextView(this).apply { text="例句：${c.example}"; textSize=14f; setTextColor(0xFF667085.toInt()) })
            card.addView(TextView(this).apply { text="${c.category} · 复习 ${c.reviewed} 次"; textSize=12f; setTextColor(0xFF98A2B3.toInt()); setPadding(0,dp(6),0,0) })
            val row=LinearLayout(this).apply { gravity=Gravity.END }
            row.addView(btn("记住了"){ db.reviewed(c.id); refresh() })
            row.addView(btn("编辑"){ edit(c) })
            row.addView(btn("删除"){ AlertDialog.Builder(this@MainActivity).setMessage("删除“${c.term}”？").setNegativeButton("取消",null).setPositiveButton("删除"){_,_->db.delete(c.id);refresh()}.show() })
            card.addView(row)
            val wrap=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(0,0,0,dp(10)); addView(card) }
            list.addView(wrap)
        }
    }
    private fun edit(c:Course?) {
        val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(20),dp(8),dp(20),0) }
        fun field(hint:String,value:String="")=EditText(this).apply { this.hint=hint; setText(value); textSize=15f }
        val term=field("英文词组",c?.term.orEmpty()); val meaning=field("中文释义",c?.meaning.orEmpty()); val example=field("英文例句",c?.example.orEmpty()); val category=field("分类：Workplace 或 Technical",c?.category?: "Workplace")
        listOf(term,meaning,example,category).forEach{box.addView(it)}
        AlertDialog.Builder(this).setTitle(if(c==null)"新增课程" else "编辑课程").setView(box).setNegativeButton("取消",null).setPositiveButton("保存"){_,_->
            if(term.text.isNotBlank()) { db.save(c?.id,term.text.toString().trim(),meaning.text.toString(),example.text.toString(),category.text.toString().ifBlank{"Workplace"}); refresh() }
        }.show()
    }
    private fun openImport() {
        val i=Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type="*/*"; putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("application/json","text/csv","text/comma-separated-values","text/plain")) }
        startActivityForResult(i,picker)
    }
    @Deprecated("Legacy activity result for broad Android compatibility")
    override fun onActivityResult(requestCode:Int,resultCode:Int,data:Intent?) {
        super.onActivityResult(requestCode,resultCode,data)
        if(requestCode==picker && resultCode==RESULT_OK) data?.data?.let { uri ->
            try {
                val raw=contentResolver.openInputStream(uri)!!.bufferedReader().use{it.readText()}
                val rows=if(raw.trimStart().startsWith("[")) {
                    val a=JSONArray(raw); (0 until a.length()).map{a.getJSONObject(it)}
                } else parseCsv(raw)
                val n=db.import(rows); AlertDialog.Builder(this).setMessage("成功导入/更新 $n 条课程。已有课程的复习次数和收藏状态会保留。").setPositiveButton("好",null).show(); refresh()
            } catch(e:Exception) { AlertDialog.Builder(this).setMessage("导入失败：${e.message}\n请使用 JSON 数组或 CSV（列名：term,meaning,example,category）。").setPositiveButton("好",null).show() }
        }
    }
    private fun parseCsv(raw:String):List<JSONObject> {
        val lines=raw.trim().lines().filter{it.isNotBlank()}
        if(lines.isEmpty()) return emptyList()
        fun split(s:String):List<String> {
            val out= mutableListOf<String>(); val b=StringBuilder(); var quote=false; var i=0
            while(i<s.length) { val ch=s[i]; if(ch=='"') { if(quote && i+1<s.length && s[i+1]=='"'){b.append('"');i++} else quote=!quote } else if(ch==',' && !quote){out.add(b.toString());b.clear()} else b.append(ch); i++ }
            out.add(b.toString()); return out
        }
        val headers=split(lines.first()).map{it.trim().lowercase()}
        return lines.drop(1).map { line ->
            val cols=split(line); JSONObject().apply { headers.forEachIndexed{idx,key->if(idx<cols.size) put(key,cols[idx].trim())} }
        }
    }
}
