import type { Client } from 'pg'
import { E2E_ERIKOISTUVA_EMAIL } from '../../support/commands/credentials'
import { dbClient, withDb } from './db-client'
import { getOpintooikeusId } from './db-helpers'

// ─── Helpers ──────────────────────────────────────────────────────────────────

async function findExistingTyoskentelyjakso(
  client: Client,
  opintooikeusId: number
): Promise<number | null> {
  const result = await client.query(
    `SELECT id FROM tyoskentelyjakso WHERE opintooikeus_id = $1 LIMIT 1`,
    [opintooikeusId]
  )
  return result.rows[0]?.id ?? null
}

async function createTyoskentelyjakso(
  client: Client,
  opintooikeusId: number,
  liitettyKoejaksoon = false,
  jaksonTiedot: {
    alkamispaiva: string
    paattymispaiva: string | null
    liitettyTerveyskeskuskoulutusjaksoon?: boolean
  } = {
    alkamispaiva: liitettyKoejaksoon ? '2025-01-01' : '2020-01-01',
    paattymispaiva: liitettyKoejaksoon ? '2025-08-31' : null,
  }
): Promise<number> {
  const kuntaResult = await client.query(`SELECT id FROM kunta LIMIT 1`)
  const kuntaId: number = kuntaResult.rows[0].id

  const tyoskentelypaikkaId: number = (
    await client.query(
      `INSERT INTO tyoskentelypaikka (nimi, tyyppi, kunta_id)
       VALUES ('E2E Testisairaala', 'YLIOPISTOLLINEN_SAIRAALA', $1)
       RETURNING id`,
      [kuntaId]
    )
  ).rows[0].id
  return (
    await client.query(
      `INSERT INTO tyoskentelyjakso
         (alkamispaiva, paattymispaiva, osaaikaprosentti, kaytannon_koulutus,
          hyvaksytty_aiempaan_erikoisalaan, liitetty_koejaksoon,
          liitetty_terveyskeskuskoulutusjaksoon,
          tyoskentelypaikka_id, opintooikeus_id)
       VALUES ($3, $4, 100, 'OMAN_ERIKOISALAN_KOULUTUS',
               false, $5, $6, $1, $2)
       RETURNING id`,
      [
        tyoskentelypaikkaId,
        opintooikeusId,
        jaksonTiedot.alkamispaiva,
        jaksonTiedot.paattymispaiva,
        liitettyKoejaksoon,
        jaksonTiedot.liitettyTerveyskeskuskoulutusjaksoon ?? false,
      ]
    )
  ).rows[0].id
}

async function ensureKoejaksoAttachment(
  client: Client,
  opintooikeusId: number,
  tyoskentelyjaksoId: number
): Promise<void> {
  await client.query(
    `UPDATE tyoskentelyjakso
     SET liitetty_koejaksoon = true,
         alkamispaiva = '2025-01-01',
         paattymispaiva = '2025-08-31',
         osaaikaprosentti = 100
     WHERE id = $1`,
    [tyoskentelyjaksoId]
  )

  await client.query(
    `INSERT INTO asiakirja_data (data)
     SELECT decode('255044462d312e370a25454f460a', 'hex')
     WHERE NOT EXISTS (
       SELECT 1 FROM asiakirja WHERE tyoskentelyjakso_id = $1
     )`,
    [tyoskentelyjaksoId]
  )

  await client.query(
    `INSERT INTO asiakirja (opintooikeus_id, tyoskentelyjakso_id, nimi, tyyppi, lisattypvm, asiakirja_data_id)
     SELECT $1, $2, 'e2e-koejakso-tyotodistus.pdf', 'application/pdf', NOW(), currval(pg_get_serial_sequence('asiakirja_data', 'id'))
     WHERE NOT EXISTS (
       SELECT 1 FROM asiakirja WHERE tyoskentelyjakso_id = $2
     )`,
    [opintooikeusId, tyoskentelyjaksoId]
  )
}

// ─── Exported task ────────────────────────────────────────────────────────────

/**
 * Tasks for seeding a työskentelyjakso (work period) for e2e test users.
 *
 * db:seedTyoskentelyjakso – Creates a työskentelyjakso for the user's active
 *                           opinto-oikeus so the arviointipyyntö form has
 *                           selectable options. Idempotent.
 * db:seedVanhentunutTyoskentelyjakso – Adds an expired work period for a graduation request.
 * db:ensureKoejaksoTyoskentelyjakso – Creates or updates a työskentelyjakso
 *                           that satisfies the vastuuhenkilön arvio prechecks.
 */
export const tyoskentelyjaksotTasks = {
  async 'db:seedTyoskentelyjakso'({
                                    email,
                                  }: {
    email: string
  }): Promise<{ tyoskentelyjaksoId: number } | null> {
    return withDb(dbClient, async (client: any) => {
      const opintooikeusId = await getOpintooikeusId(client, email)
      if (!opintooikeusId) return null

      const existingId = await findExistingTyoskentelyjakso(client, opintooikeusId)
      if (existingId) return { tyoskentelyjaksoId: existingId }

      const tyoskentelyjaksoId = await createTyoskentelyjakso(client, opintooikeusId)
      return { tyoskentelyjaksoId }
    })
  },

  async 'db:seedVanhentunutTyoskentelyjakso'({ email }: { email: string }): Promise<number> {
    return withDb(dbClient, async (client: Client) => {
      const opintooikeusId = await getOpintooikeusId(client, email)
      if (!opintooikeusId) throw new Error(`Missing active study right for ${email}`)

      return createTyoskentelyjakso(client, opintooikeusId, false, {
        alkamispaiva: '2010-01-01',
        paattymispaiva: '2010-06-30',
      })
    })
  },

  async 'db:seedYekFirstPeriods'({ firstPeriodLocked }: { firstPeriodLocked: boolean }) {
    return withDb(dbClient, async (client) => {
      const opintooikeusId = await getOpintooikeusId(client, E2E_ERIKOISTUVA_EMAIL)
      if (!opintooikeusId) throw new Error('Missing active study right for the YEK test user')

      const { rowCount } = await client.query(
        `UPDATE erikoistuva_laakari el
         SET laillistamispaiva = '2021-01-01',
             laakarikoulutussuoritettusuomitaibelgia = false,
             laakarikoulutussuoritettumuukuinsuomitaibelgia = false
         FROM opintooikeus o
         WHERE o.id = $1 AND o.erikoisala_id = 61 AND o.erikoistuva_laakari_id = el.id`,
        [opintooikeusId]
      )
      if (rowCount !== 1) throw new Error('Expected an active YEK study right')

      const laterPeriodId = await createTyoskentelyjakso(client, opintooikeusId, false, {
        alkamispaiva: '2024-03-01',
        paattymispaiva: '2024-04-30',
      })
      const firstPeriodId = await createTyoskentelyjakso(client, opintooikeusId, false, {
        alkamispaiva: '2024-01-01',
        paattymispaiva: '2024-02-29',
        liitettyTerveyskeskuskoulutusjaksoon: firstPeriodLocked,
      })

      return {
        opintooikeusId: Number(opintooikeusId),
        firstPeriodId: Number(firstPeriodId),
        laterPeriodId: Number(laterPeriodId),
      }
    })
  },

  async 'db:ensureKoejaksoTyoskentelyjakso'({
                                              email,
                                            }: {
    email: string
  }): Promise<{ tyoskentelyjaksoId: number } | null> {
    return withDb(dbClient, async (client: any) => {
      const opintooikeusId = await getOpintooikeusId(client, email)
      if (!opintooikeusId) return null

      const existingId = await findExistingTyoskentelyjakso(client, opintooikeusId)
      const tyoskentelyjaksoId =
        existingId ?? (await createTyoskentelyjakso(client, opintooikeusId, true))

      await ensureKoejaksoAttachment(client, opintooikeusId, tyoskentelyjaksoId)
      return { tyoskentelyjaksoId }
    })
  },
}
