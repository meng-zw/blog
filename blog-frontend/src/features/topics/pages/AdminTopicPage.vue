<template>
  <section class="admin-page topic-page">
    <header class="admin-page__heading"><p class="admin-page__eyebrow">内容组织</p><h1>专题管理</h1></header>
    <form class="admin-card filters" aria-label="专题筛选" @submit.prevent="applyFilters"><label>状态<ElSelect placement="bottom-start" :offset="8" v-model="statusFilter"><ElOption value="" label="全部" /><ElOption value="DRAFT" label="草稿" /><ElOption value="PUBLISHED" label="发布" /></ElSelect></label><label>关键词<input v-model="keywordFilter"></label><button>筛选</button></form>
    <form class="admin-card admin-form" @submit.prevent="save">
      <h2>{{ editingId ? '编辑专题' : '新建专题' }}</h2>
      <label>名称<input v-model="form.name" required maxlength="160"></label>
      <label>描述<textarea v-model="form.description" /></label>
      <label>封面<input type="file" :accept="ACCEPTED_IMAGE_TYPES" @change="uploadCover"></label>
      <img v-if="coverUrl" class="cover" :src="coverUrl" alt="专题封面预览">
      <div class="topic-options">
        <label>状态<ElSelect placement="bottom-start" :offset="8" v-model="form.status"><ElOption value="DRAFT" label="草稿" /><ElOption value="PUBLISHED" label="发布" /></ElSelect></label>
        <label>排序<input v-model.number="form.sortOrder" type="number" min="0"></label>
      </div>
      <fieldset><legend>专题文章（拖动或使用按钮调整）</legend>
        <div class="article-search" role="search" aria-label="搜索文章"><label>文章关键词<input v-model="articleKeyword" @keyup.enter.prevent="searchArticles"></label><button type="button" @click="searchArticles">搜索</button></div>
        <label v-for="a in articleResults" :key="a.id"><input type="checkbox" :checked="form.articleIds.includes(a.id)" @change="toggle(a)">{{ a.title }}</label>
        <nav aria-label="文章搜索分页"><button type="button" :disabled="articlePage===0" @click="loadArticlePage(articlePage-1)">上一页</button><span>第 {{articlePage+1}} 页</span><button type="button" :disabled="articlePage+1>=articleTotalPages" @click="loadArticlePage(articlePage+1)">下一页</button></nav>
        <ol><li v-for="(articleId,index) in form.articleIds" :key="articleId" draggable="true" @dragstart="dragIndex=index" @dragover.prevent @drop="dropAt(index)">
          {{ title(articleId) }}
          <button type="button" :aria-label="`移除 ${title(articleId)}`" @click="removeSelected(articleId)">移除</button>
          <button type="button" :disabled="index===0" :aria-label="`上移 ${title(articleId)}`" @click="move(index,-1)">↑</button>
          <button type="button" :disabled="index===form.articleIds.length-1" :aria-label="`下移 ${title(articleId)}`" @click="move(index,1)">↓</button>
        </li></ol>
      </fieldset>
      <p v-if="error" role="alert">{{ error }}</p>
      <button class="admin-button">保存专题</button><button v-if="editingId" type="button" @click="reset">取消编辑</button>
    </form>
    <div class="admin-card"><article v-for="t in topics" :key="t.id" class="row"><div><h3>{{t.name}}</h3><p>{{t.status}} · 排序 {{t.sortOrder}}</p></div><button @click="edit(t)">编辑</button><button class="danger" @click="askDelete(t.id,t.name)">删除</button></article><nav aria-label="专题分页"><button :disabled="page===0" @click="goPage(page-1)">上一页</button><button :disabled="page+1>=totalPages" @click="goPage(page+1)">下一页</button></nav></div>
    <dialog ref="confirmDialog" aria-labelledby="topic-delete-title" aria-describedby="topic-delete-description"><h2 id="topic-delete-title">确认删除专题？</h2><p id="topic-delete-description">删除“{{deleteName}}”后无法恢复。</p><button @click="remove">确认删除</button><button @click="confirmDialog?.close()">取消</button></dialog>
  </section>
</template>
<script setup lang="ts">
import { ElSelect, ElOption } from 'element-plus'

import { nextTick, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import type { AdminArticleSummaryResponse, TopicWriteRequest } from '../../../shared/api/contracts'
import { ACCEPTED_IMAGE_TYPES } from '../../media/api'
import { uploadMedia } from '../../media/uploader'
import { listAdminArticles, lookupAdminArticles } from '../../articles/admin-api'
import { createTopic, listTopics, loadTopic, removeTopic, updateTopic, type AdminTopic } from '../admin-api'
const route=useRoute(),router=useRouter(),page=ref(Math.max(0,Number(route.query.page)||0)),statusFilter=ref(String(route.query.status??'')),keywordFilter=ref(String(route.query.keyword??'')),totalPages=ref(0),topics=ref<AdminTopic[]>([]),articleResults=ref<AdminArticleSummaryResponse[]>([]),selectedArticles=ref(new Map<number,AdminArticleSummaryResponse>()),articlePage=ref(0),articleTotalPages=ref(0),articleKeyword=ref(''),editingId=ref<number|null>(null),error=ref(''),confirmDialog=ref<HTMLDialogElement>(),deleteId=ref<number|null>(null),deleteName=ref(''),coverUrl=ref(''),dragIndex=ref(-1)
const form=reactive<TopicWriteRequest>({name:'',description:'',coverMediaId:null,status:'DRAFT',articleIds:[],sortOrder:0})
async function load(){const topicPage=await listTopics(page.value,20,statusFilter.value||undefined,keywordFilter.value||undefined);topics.value=topicPage.items;totalPages.value=topicPage.totalPages}
async function loadArticlePage(value=0){const result=await listAdminArticles({page:value,size:20,keyword:articleKeyword.value.trim()||undefined});articleResults.value=result.items;articlePage.value=result.page;articleTotalPages.value=result.totalPages}
async function searchArticles(){await loadArticlePage(0)}
async function applyFilters(){await router.replace({query:{...route.query,page:undefined,status:statusFilter.value||undefined,keyword:keywordFilter.value.trim()||undefined}})}
async function goPage(value:number){await router.replace({query:{...route.query,page:value||undefined}})}
function title(id:number){return selectedArticles.value.get(id)?.title??`文章 #${id}`}
function toggle(article:AdminArticleSummaryResponse){const i=form.articleIds.indexOf(article.id);if(i<0){form.articleIds.push(article.id);selectedArticles.value.set(article.id,article)}else removeSelected(article.id)}
function removeSelected(id:number){const i=form.articleIds.indexOf(id);if(i>=0)form.articleIds.splice(i,1);selectedArticles.value.delete(id)}
function move(i:number,d:number){const j=i+d;if(j<0||j>=form.articleIds.length)return;[form.articleIds[i],form.articleIds[j]]=[form.articleIds[j]!,form.articleIds[i]!]}
function dropAt(index:number){if(dragIndex.value<0||dragIndex.value===index)return;const [id]=form.articleIds.splice(dragIndex.value,1);if(id!==undefined)form.articleIds.splice(index,0,id);dragIndex.value=-1}
async function edit(t:AdminTopic){const detail=await loadTopic(t.id);const selected=detail.articleIds.length?await lookupAdminArticles(detail.articleIds):[];selectedArticles.value=new Map(selected.map(a=>[a.id,a]));editingId.value=detail.id;Object.assign(form,{name:detail.name,description:detail.description??'',status:detail.status,sortOrder:detail.sortOrder,articleIds:[...detail.articleIds],coverMediaId:detail.coverMediaId});coverUrl.value=detail.coverUrl??''}
function reset(){editingId.value=null;selectedArticles.value.clear();Object.assign(form,{name:'',description:'',status:'DRAFT',sortOrder:0,articleIds:[],coverMediaId:null});coverUrl.value=''}
async function uploadCover(e:Event){const file=(e.target as HTMLInputElement).files?.[0];if(!file)return;try{const media=await uploadMedia(file,'TOPIC_COVER');form.coverMediaId=media.mediaId;coverUrl.value=media.url}catch{error.value='专题封面上传失败'}}
async function save(){const request={...form,articleIds:[...form.articleIds]};try{editingId.value?await updateTopic(editingId.value,request):await createTopic(request);reset();await load()}catch{error.value='专题保存失败'}}
async function askDelete(id:number,name:string){deleteId.value=id;deleteName.value=name;if(typeof confirmDialog.value?.showModal==="function")confirmDialog.value.showModal();else confirmDialog.value?.setAttribute("open","");await nextTick();confirmDialog.value?.querySelector<HTMLButtonElement>('button')?.focus()}
async function remove(){if(!deleteId.value)return;try{await removeTopic(deleteId.value);confirmDialog.value?.close();await load()}catch{error.value='专题删除失败'}}

watch(()=>route.query,()=>{page.value=Math.max(0,Number(route.query.page)||0);statusFilter.value=String(route.query.status??'');keywordFilter.value=String(route.query.keyword??'');void load()},{deep:true});onMounted(()=>{void load();void loadArticlePage()})
</script>
<style scoped>
.topic-page { --topic-border: #e4ddd6; --topic-accent: #70533e; }
.topic-page .admin-card { padding: 28px; border-radius: 14px; }
.admin-form { display: grid; gap: 24px; }
.admin-form h2 { margin: 0; font-size: 20px; }
.topic-page label { display: grid; gap: 8px; font-size: 14px; font-weight: 500; color: #51463d; }
.topic-page input:not([type="checkbox"]), .topic-page select, .topic-page textarea {
  box-sizing: border-box; width: 100%; min-width: 0; padding: 10px 12px;
  border: 1px solid var(--topic-border); border-radius: 8px;
  background: #fff; color: #302b26; font: inherit; line-height: 1.5;
}
.topic-page select { min-height: 42px; }
.topic-page textarea { min-height: 112px; resize: vertical; }
.topic-page input:focus-visible, .topic-page select:focus-visible, .topic-page textarea:focus-visible {
  outline: 2px solid #b79b80; outline-offset: 2px;
}
.topic-page input[type="file"] { background: #faf8f5; border-style: dashed; }
.topic-page input[type="file"]::file-selector-button {
  margin-right: 12px; padding: 7px 12px; border: 0; border-radius: 6px;
  background: #eee7df; color: #514032; cursor: pointer;
}
.topic-options { display: grid; grid-template-columns: repeat(2, minmax(0, 1fr)); gap: 20px; max-width: 560px; }
.topic-page button {
  padding: 9px 16px; border: 1px solid var(--topic-border); border-radius: 8px;
  background: #fff; color: #514032; font: inherit; font-size: 14px; cursor: pointer;
}
.topic-page button:hover:not(:disabled) { background: #f4efe9; border-color: #bca58f; }
.topic-page button:disabled { opacity: .45; cursor: not-allowed; }
.topic-page .admin-button { justify-self: start; background: var(--topic-accent); color: white; padding: 11px 22px; }
.topic-page .admin-button:hover { background: #59412f; }
.filters { display: flex; align-items: end; gap: 16px; flex-wrap: wrap; }
.filters label:last-of-type { flex: 1; min-width: 180px; }
.topic-page fieldset { min-width: 0; margin: 0; padding: 20px; border: 1px solid var(--topic-border); border-radius: 10px; }
.topic-page legend { padding: 0 8px; font-size: 14px; font-weight: 600; color: #665341; }
.article-search { display: flex; align-items: end; gap: 12px; margin-bottom: 20px; }
.article-search label { flex: 1; min-width: 0; }
.article-search button { flex-shrink: 0; min-height: 42px; }
fieldset > label { display: flex; align-items: center; gap: 10px; padding: 12px 0; border-bottom: 1px solid #f0ebe5; }
input[type="checkbox"] { accent-color: var(--topic-accent); width: 16px; height: 16px; }
.topic-page nav { display: flex; justify-content: flex-end; align-items: center; gap: 12px; margin-top: 20px; font-size: 13px; color: #807165; }
.topic-page ol { padding: 0; list-style: none; }
.topic-page li { display: flex; flex-wrap: wrap; align-items: center; gap: 8px; padding: 12px; margin-top: 8px; background: #faf8f5; border-radius: 8px; }
.row { display: flex; align-items: center; gap: 12px; padding: 16px 0; border-bottom: 1px solid var(--topic-border); }
.row div { flex: 1; min-width: 0; }
.row h3 { margin: 0 0 6px; font-size: 16px; }
.row p { margin: 0; font-size: 13px; color: #8b7d70; }
.topic-page .danger { color: #a34234; }
.cover { width: min(100%, 360px); max-height: 200px; object-fit: cover; border-radius: 10px; }
@media (max-width: 640px) {
  .topic-page .admin-card { padding: 18px; }
  .topic-options { grid-template-columns: 1fr; }
  .topic-page fieldset { padding: 12px; }
  .article-search { flex-wrap: wrap; }
}
</style>
