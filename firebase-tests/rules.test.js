// Run: copy ../firestore.rules here, then npm install && npm test
import { readFileSync } from 'node:fs'
import { after, before, beforeEach, test } from 'node:test'
import { assertFails as no, assertSucceeds as yes, initializeTestEnvironment } from '@firebase/rules-unit-testing'
import { arrayUnion, collection, deleteDoc, doc, getDoc, getDocs, or, query, setDoc, updateDoc, where, writeBatch } from 'firebase/firestore'

const H = 3_600_000
let env
const db = (uid) => (uid ? env.authenticatedContext(uid) : env.unauthenticatedContext()).firestore()
const seed = (path, data) => env.withSecurityRulesDisabled((c) => setDoc(doc(c.firestore(), path), data))
const friends = (a, b) => seed(`friendships/${[a, b].sort().join('_')}`, { players: [a, b].sort(), names: { [a]: a, [b]: b } })
const duel = (over = {}) => ({
  kind: 'DUEL', metric: 'STEPS', target: null, startMs: Date.now(), endMs: Date.now() + 24 * H, creator: 'ann',
  players: ['ann', 'bob'], names: { ann: 'Ann', bob: 'Bob' }, accepted: ['ann'], declined: [], progress: {}, ...over,
})
const running = (over = {}) => duel({ startMs: Date.now() - 2 * H, endMs: Date.now() + 22 * H, accepted: ['ann', 'bob'], ...over })
const report = (value, over = {}) => ({ value, reachedAtMs: null, syncedMs: Date.now() - 1000, ...over })

before(async () => {
  env = await initializeTestEnvironment({ projectId: 'demo-stepduel', firestore: { rules: readFileSync('firestore.rules', 'utf8'), host: '127.0.0.1', port: 8787 } })
})
after(() => env.cleanup())
beforeEach(async () => { await env.clearFirestore(); await friends('ann', 'bob') })

test('profiles are visible to me and my friends only', async () => {
  await seed('users/ann', { name: 'Ann', code: 'ABCDEF', badges: [] })
  await yes(getDoc(doc(db('ann'), 'users/ann')))
  await yes(getDoc(doc(db('bob'), 'users/ann')))
  await no(getDoc(doc(db('eve'), 'users/ann')))
  await no(getDoc(doc(db(null), 'users/ann')))
  await yes(setDoc(doc(db('ann'), 'users/ann'), { badges: ['day_5k'] }, { merge: true }))
  await no(setDoc(doc(db('bob'), 'users/ann'), { badges: [] }, { merge: true }))
})

test('first sign-in creates profile and code together, and codes cannot be listed or taken', async () => {
  const d = db('eve'), b = writeBatch(d)
  b.set(doc(d, 'users/eve'), { name: 'Eve', code: 'K7WPX4', badges: [] })
  b.set(doc(d, 'friendCodes/K7WPX4'), { uid: 'eve', name: 'Eve' })
  await yes(b.commit())
  await yes(getDoc(doc(db('ann'), 'friendCodes/K7WPX4')))
  await yes(getDoc(doc(db('ann'), 'friendCodes/ZZZZZZ')))
  await no(getDocs(collection(db('ann'), 'friendCodes')))
  await no(setDoc(doc(db('ann'), 'friendCodes/K7WPX4'), { uid: 'ann', name: 'Ann' }))
})

test('friendship needs the other person to accept', async () => {
  const request = { from: 'eve', to: 'ann', fromName: 'Eve', toName: 'Ann' }
  const friendship = { players: ['ann', 'eve'], names: { ann: 'Ann', eve: 'Eve' } }
  await no(setDoc(doc(db('eve'), 'friendships/ann_eve'), friendship))
  await yes(setDoc(doc(db('eve'), 'friendRequests/eve_ann'), request))
  await no(setDoc(doc(db('eve'), 'friendRequests/bob_ann'), { ...request, from: 'bob' }))
  await no(setDoc(doc(db('eve'), 'friendships/ann_eve'), friendship))
  const d = db('ann')
  await yes(getDocs(query(collection(d, 'friendRequests'), or(where('from', '==', 'ann'), where('to', '==', 'ann')))))
  const b = writeBatch(d); b.set(doc(d, 'friendships/ann_eve'), friendship); b.delete(doc(d, 'friendRequests/eve_ann'))
  await yes(b.commit())
  await yes(getDocs(query(collection(d, 'friendships'), where('players', 'array-contains', 'ann'))))
  await no(getDoc(doc(db('zed'), 'friendships/ann_eve')))
  await yes(deleteDoc(doc(db('eve'), 'friendships/ann_eve')))
})

test('only friends can be challenged, on valid terms', async () => {
  const make = (id, data, uid = 'ann') => setDoc(doc(db(uid), `challenges/${id}`), data)
  await yes(make('1', duel()))
  await no(make('2', duel({ players: ['ann', 'eve'] })))
  await no(make('3', duel(), 'bob'))
  await no(make('4', duel({ accepted: ['ann', 'bob'] })))
  await no(make('5', duel({ progress: { ann: report(9000) } })))
  await no(make('6', duel({ startMs: Date.now() - 48 * H })))
  await no(make('7', duel({ kind: 'RACE' })))
  await yes(make('8', duel({ kind: 'RACE', target: 50_000 })))
  await no(make('9', duel({ players: ['ann', 'ann'] })))
})

test('a ten-player race of friends is allowed', async () => {
  const others = [...'cdefghijk'].map((c) => `p${c}`)
  for (const o of others) await friends('ann', o)
  await yes(setDoc(doc(db('ann'), 'challenges/big'), duel({ kind: 'RACE', target: 50_000, players: ['ann', ...others], names: {} })))
  await no(setDoc(doc(db('ann'), 'challenges/big2'), duel({ kind: 'RACE', target: 50_000, players: ['ann', ...others.slice(1), 'stranger'], names: {} })))
})

test('strangers cannot read or join a challenge', async () => {
  await seed('challenges/1', duel())
  await yes(getDoc(doc(db('bob'), 'challenges/1')))
  await no(getDoc(doc(db('eve'), 'challenges/1')))
  await no(updateDoc(doc(db('eve'), 'challenges/1'), { accepted: arrayUnion('eve') }))
  await yes(getDocs(query(collection(db('bob'), 'challenges'), where('players', 'array-contains', 'bob'))))
  await no(getDocs(collection(db('bob'), 'challenges')))
})

test('players answer only for themselves, once, and cannot change terms', async () => {
  await seed('challenges/1', duel())
  const c = (uid) => doc(db(uid), 'challenges/1')
  await no(updateDoc(c('ann'), { accepted: arrayUnion('bob') }))
  await no(updateDoc(c('bob'), { accepted: arrayUnion('bob'), endMs: Date.now() + 48 * H }))
  await yes(updateDoc(c('bob'), { accepted: arrayUnion('bob') }))
  await no(updateDoc(c('bob'), { declined: arrayUnion('bob') }))
  await no(updateDoc(c('ann'), { target: 5 }))
  await no(deleteDoc(c('ann')))
})

test('steps: only my own, never fewer, never impossibly many', async () => {
  await seed('challenges/1', running({ progress: { ann: report(4000, { syncedMs: Date.now() - H }) } }))
  const c = (uid) => doc(db(uid), 'challenges/1')
  await yes(updateDoc(c('bob'), { 'progress.bob': report(3000) }))
  await no(updateDoc(c('bob'), { 'progress.ann': report(4001) }))
  await yes(updateDoc(c('ann'), { 'progress.ann': report(5000) }))
  await no(updateDoc(c('ann'), { 'progress.ann': report(4999) }))
  await no(updateDoc(c('ann'), { 'progress.ann': report(60_000) }))
  await no(updateDoc(c('ann'), { 'progress.ann': report(5100, { syncedMs: Date.now() + 5 * H }) }))
  await no(updateDoc(c('ann'), { 'progress.ann': report(5100, { reachedAtMs: Date.now() - H }) })) // not a race
})

test('steps need an accepted challenge that has started', async () => {
  await seed('challenges/1', running({ accepted: ['ann'] }))
  await no(updateDoc(doc(db('bob'), 'challenges/1'), { 'progress.bob': report(10) }))
  await seed('challenges/2', running({ startMs: Date.now() + 5 * H }))
  await no(updateDoc(doc(db('bob'), 'challenges/2'), { 'progress.bob': report(10) }))
})

test('race finish times must be real and cannot move', async () => {
  await seed('challenges/1', running({ kind: 'RACE', target: 5000 }))
  const c = doc(db('ann'), 'challenges/1')
  await no(updateDoc(c, { 'progress.ann': report(4999, { reachedAtMs: Date.now() - H }) }))
  await no(updateDoc(c, { 'progress.ann': report(5200, { reachedAtMs: Date.now() - 9 * H }) }))
  const at = Date.now() - H
  await yes(updateDoc(c, { 'progress.ann': report(5200, { reachedAtMs: at }) }))
  await no(updateDoc(c, { 'progress.ann': report(5300, { reachedAtMs: at - 1000 }) }))
  await yes(updateDoc(c, { 'progress.ann': report(5300, { reachedAtMs: at }) }))
})

test('a deleted account can remove only its own name', async () => {
  await seed('challenges/1', running())
  await yes(updateDoc(doc(db('bob'), 'challenges/1'), { 'names.bob': '—' }))
  await no(updateDoc(doc(db('bob'), 'challenges/1'), { 'names.ann': 'x' }))
})
