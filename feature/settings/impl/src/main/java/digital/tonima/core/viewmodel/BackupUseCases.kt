package digital.tonima.core.viewmodel

import digital.tonima.core.data.usecases.ExportBackupUseCase
import digital.tonima.core.data.usecases.ImportBackupUseCase
import javax.inject.Inject

class BackupUseCases
    @Inject
    constructor(
        val exportBackup: ExportBackupUseCase,
        val importBackup: ImportBackupUseCase,
    )
